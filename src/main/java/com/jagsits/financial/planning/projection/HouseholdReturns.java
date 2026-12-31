package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.ClaimedDependant;
import com.jagsits.financial.personal.tax.DividendSlip;
import com.jagsits.financial.personal.tax.MarriageInYear;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxPolicy;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.personal.tax.T2125Lines;
import com.jagsits.financial.personal.tax.T3Slip;
import com.jagsits.financial.personal.tax.T5Slip;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.common.CarriedBack;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Works a year's returns from each person's income as the run booked it and the year's {@link YearInputs}: a pure
 * function of them and of what a round is given at its start (the run's facts, its rights or things), holding and
 * reading nothing a round changes, so {@link HouseholdTax} keeps what it gives by what it was given.
 */
final class HouseholdReturns {

    private final PersonalTaxEngine taxEngine;
    private final HouseholdTaxFacts facts;
    private final Timeline timeline;
    private final LifeEvents events;
    private final RightsOrThings rightsOrThings;
    private final PersonalTaxRequests requests;
    private final RoundPayroll roundPayroll;

    HouseholdReturns(
            PersonalTaxEngine taxEngine,
            HouseholdTaxFacts facts,
            RightsOrThings rightsOrThings,
            PersonalTaxRequests requests,
            RoundPayroll roundPayroll) {
        this.taxEngine = taxEngine;
        this.facts = facts;
        this.timeline = facts.timeline();
        this.events = facts.events();
        this.rightsOrThings = rightsOrThings;
        this.requests = requests;
        this.roundPayroll = roundPayroll;
    }

    /** Per-round payroll facts needed by personal tax returns and {@link PersonalTaxRequests}. */
    @Builder(toBuilder = true)
    record RoundPayroll(
            Map<Year, Map<PersonId, TaxpayerIncome.SelfEmployedCpp>> selfEmployedCpp,
            Map<Year, Map<PersonId, List<IncomeProjector.EmployeeT4>>> t4s,
            Map<PersonId, YearMonth> cppElectedToStop,
            Map<PersonId, YearMonth> cppRetirementPensionFirstPayment) {

        static final RoundPayroll NONE = RoundPayroll.builder()
                .selfEmployedCpp(Map.of())
                .t4s(Map.of())
                .cppElectedToStop(Map.of())
                .cppRetirementPensionFirstPayment(Map.of())
                .build();

        RoundPayroll {
            selfEmployedCpp = Map.copyOf(selfEmployedCpp);
            t4s = Map.copyOf(t4s);
            cppElectedToStop = Map.copyOf(cppElectedToStop);
            cppRetirementPensionFirstPayment = Map.copyOf(cppRetirementPensionFirstPayment);
        }

        static RoundPayroll of(List<IncomeProjector.IncomeYear> years) {
            if (years.isEmpty()) {
                return NONE;
            }
            var seCpp = new LinkedHashMap<Year, Map<PersonId, TaxpayerIncome.SelfEmployedCpp>>();
            var t4sByYear = new LinkedHashMap<Year, Map<PersonId, List<IncomeProjector.EmployeeT4>>>();
            for (var y : years) {
                if (!y.selfEmployedCpp().isEmpty()) {
                    seCpp.put(y.year(), Map.copyOf(y.selfEmployedCpp()));
                }
                if (!y.t4s().isEmpty()) {
                    var byEmp = new LinkedHashMap<PersonId, List<IncomeProjector.EmployeeT4>>();
                    for (var t4 : y.t4s()) {
                        byEmp.computeIfAbsent(t4.employeeId(), _ -> new ArrayList<>())
                                .add(t4);
                    }
                    var frozen = new LinkedHashMap<PersonId, List<IncomeProjector.EmployeeT4>>();
                    byEmp.forEach((id, list) -> frozen.put(id, List.copyOf(list)));
                    t4sByYear.put(y.year(), Map.copyOf(frozen));
                }
            }
            var first = years.getFirst();
            return RoundPayroll.builder()
                    .selfEmployedCpp(seCpp)
                    .t4s(t4sByYear)
                    .cppElectedToStop(first.cppElectedToStop())
                    .cppRetirementPensionFirstPayment(first.cppRetirementPensionFirstPayment())
                    .build();
        }

        TaxpayerIncome.SelfEmployedCpp selfEmployedCpp(Year year, PersonId personId) {
            return selfEmployedCpp
                    .getOrDefault(year, Map.of())
                    .getOrDefault(personId, TaxpayerIncome.SelfEmployedCpp.NONE);
        }

        List<IncomeProjector.EmployeeT4> t4s(Year year, PersonId personId) {
            return t4s.getOrDefault(year, Map.of()).getOrDefault(personId, List.of());
        }

        Optional<YearMonth> findCppElectedToStop(PersonId personId) {
            return Optional.ofNullable(cppElectedToStop.get(personId));
        }

        Optional<YearMonth> findCppRetirementPensionFirstPayment(PersonId personId) {
            return Optional.ofNullable(cppRetirementPensionFirstPayment.get(personId));
        }
    }

    /**
     * The year's returns. A death's rights or things go on the final return, or by election on a separate return with
     * its own personal credits (ITA s. 70(2)), whichever leaves less tax: the separate return's tax is then the
     * deceased's rightsOrThingsTax, beside their final return's.
     *
     * @param carriedBack each person's losses of later years carried back to this one, added to what they carried in
     */
    PersonalTaxEngine.Household of(
            Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack, YearInputs inputs) {
        return of(income, carriedBack, inputs, facts.splitting(inputs.year()), null);
    }

    /** The year's returns with the couple's T1032 split as given, {@code asElected} where one was elected. */
    PersonalTaxEngine.Household of(
            Map<PersonId, ReturnAmounts> income,
            Map<PersonId, CarriedBack> carriedBack,
            YearInputs inputs,
            PensionSplitting splitting,
            PersonalTaxEngine.@Nullable ElectedSplit asElected) {
        var incomes = incomes(income, carriedBack, inputs);
        return returns(incomes, inputs, splitting, asElected, childCareFor(inputs, incomes.keySet()));
    }

    /**
     * Each one's adjusted income before the OAS recovery on {@code income} alone, as booked so far: no rights or
     * things, no child care, and of the year only what {@code inputs} gives (a separating couple's income while
     * married, worked out with no split income taken out and none of the separation incomes it gives).
     */
    Map<PersonId, Money> adjustedIncomesAsBooked(Map<PersonId, ReturnAmounts> income, YearInputs inputs) {
        if (income.isEmpty()) {
            return Map.of();
        }
        var returns =
                returns(incomes(income, false, Map.of(), inputs), inputs, facts.splitting(inputs.year()), null, null);
        var adjusted = new LinkedHashMap<PersonId, Money>();
        returns.taxes().forEach((id, tax) -> adjusted.put(id, tax.adjustedIncomeBeforeRecovery()));
        adjusted.keySet().retainAll(income.keySet());
        return adjusted;
    }

    Map<PersonId, TaxpayerIncome> incomes(
            Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack, YearInputs inputs) {
        return incomes(income, true, carriedBack, inputs);
    }

    /** The dependants claimed in the year, each with their medical expenses and their own return's net income. */
    List<ClaimedDependant> claimed(YearInputs inputs) {
        var base = facts.claimable(inputs.year());
        var byPatient = inputs.medicalByPatient();
        var dependants = inputs.dependants();
        if (byPatient.isEmpty() && dependants.netIncomes().isEmpty()) {
            return base;
        }
        return base.stream()
                .map(d -> {
                    var updated = d;
                    if (updated.id() != null) {
                        var entries = byPatient.get(updated.id());
                        if (entries != null && !entries.isEmpty()) {
                            updated = updated.withMedicalExpenses(entries);
                        }
                        Money depNet = dependants.netIncome(updated.id());
                        if (depNet.isPositive()) {
                            updated = updated.withNetIncome(depNet);
                        }
                    }
                    return updated;
                })
                .toList();
    }

    private PersonalTaxEngine.@Nullable ChildCare childCareFor(YearInputs inputs, Set<PersonId> people) {
        Year year = inputs.year();
        var payments = inputs.childCarePayments();
        if (payments.isEmpty()) {
            return null;
        }
        var weeks = new LinkedHashMap<PersonId, Integer>();
        people.forEach(id -> weeks.put(id, requests.weeksOtherCouldNotCare(year, id, people)));
        boolean supporting = requests.supportingPersons(year, people);
        return PersonalTaxEngine.ChildCare.builder()
                .payments(payments)
                .supportingPersons(supporting)
                .electedHigherIncome(requests.electedHigherIncome(year, people))
                .weeks(weeks)
                .build();
    }

    private PersonalTaxEngine.Household returns(
            Map<PersonId, TaxpayerIncome> incomes,
            YearInputs inputs,
            PensionSplitting splitting,
            PersonalTaxEngine.@Nullable ElectedSplit asElected,
            PersonalTaxEngine.@Nullable ChildCare yearChildCare) {
        Year year = inputs.year();
        var policy = PersonalTaxPolicy.builder().pensionSplit(splitting).build();
        Money donationsAvailable = inputs.gifts()
                .pooled()
                .plus(Money.sum(inputs.carriedIn().donations().values()));
        return withTheDead(
                year,
                incomes,
                alive -> taxEngine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                        .year(year)
                        .incomes(alive)
                        .policy(policy)
                        .asElected(asElected)
                        .couple(events.isCouple(year))
                        .donations(donationsAvailable.minus(householdGiftsHeld(alive)))
                        .dependants(claimed(inputs))
                        .childCare(yearChildCare)
                        .inflation(facts.market().indexation())
                        .build()));
    }

    /**
     * Of the household's gifts, what the claims held take ({@link YearGifts#claimHeld}): each past the claimant's own,
     * claimed first. The others choose from what they leave, as the calculator gives the engine the pool.
     */
    private static Money householdGiftsHeld(Map<PersonId, TaxpayerIncome> incomes) {
        return Money.sum(incomes.values().stream()
                .flatMap(i -> i.findGiftsClaimed().stream()
                        .map(claimed -> claimed.minus(i.credits().ownGifts()).atLeastZero()))
                .toList());
    }

    /**
     * The year's returns of those alive in it, and a nil return for each who died before it, worked alone: one who died
     * earlier is no one's spouse, claimant or eligible individual in the year (ITA s. 118(1)(b)), as the calculator's
     * request leaves them out ({@link PersonalTaxRequests#request}).
     */
    private PersonalTaxEngine.Household withTheDead(
            Year year,
            Map<PersonId, TaxpayerIncome> incomes,
            Function<Map<PersonId, TaxpayerIncome>, PersonalTaxEngine.Household> returns) {
        var alive = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var dead = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((id, income) -> (events.isAlive(id, year) ? alive : dead).put(id, income));
        if (dead.isEmpty()) {
            return returns.apply(incomes);
        }
        var household = returns.apply(alive);
        var taxes = new LinkedHashMap<>(household.taxes());
        var claimed = new LinkedHashMap<>(household.claimed());
        var policy =
                PersonalTaxPolicy.builder().pensionSplit(facts.splitting(year)).build();
        dead.forEach((id, income) -> {
            var alone = taxEngine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                    .year(year)
                    .incomes(Map.of(id, income))
                    .policy(policy)
                    .inflation(facts.market().indexation())
                    .build());
            taxes.put(id, getRequired(alone.taxes(), id));
            claimed.put(id, getRequired(alone.claimed(), id));
        });
        return PersonalTaxEngine.Household.builder()
                .taxes(facts.inPlanOrder(taxes))
                .claimed(facts.inPlanOrder(claimed))
                .dependants(household.dependants())
                .build();
    }

    /** The lines' dividends are the slips', which the calculator writes at the cent, each slip's boxes as written. */
    private static T1Income withSlips(T1Income lines, Map<PayerId, T5Slip> t5Slips, Map<PayerId, T3Slip> t3Slips) {
        return lines.toBuilder()
                .eligibleDividends(slipTotal(t5Slips, t3Slips, DividendSlip::getEligibleDividends))
                .nonEligibleDividends(slipTotal(t5Slips, t3Slips, DividendSlip::getNonEligibleDividends))
                .build();
    }

    /** Split income's dividends are among the slips' (T1206 takes them from lines 12000 and 12010), so no more. */
    private static SplitDividends within(SplitDividends split, T1Income lines) {
        return SplitDividends.of(
                split.eligible().min(lines.eligibleDividends()),
                split.nonEligible().min(lines.nonEligibleDividends()),
                split.other().min(lines.otherIncome()));
    }

    private static Money slipTotal(
            Map<PayerId, T5Slip> t5Slips, Map<PayerId, T3Slip> t3Slips, Function<DividendSlip, Money> box) {
        return DividendSlip.sum(List.copyOf(t5Slips.values()), List.copyOf(t3Slips.values()), box);
    }

    private static <S extends DividendSlip> List<S> byPayer(Map<PayerId, S> slips) {
        return slips.values().stream()
                .sorted(comparing(slip -> slip.getPayerId().value()))
                .toList();
    }

    private Map<PersonId, TaxpayerIncome> incomes(
            Map<PersonId, ReturnAmounts> incomeByPerson,
            boolean withRightsOrThings,
            Map<PersonId, CarriedBack> carriedBack,
            YearInputs inputs) {
        Year year = inputs.year();
        var carriedIn = inputs.carriedIn();
        var gifts = inputs.gifts();
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var estateGifts = gifts.ofEstates(facts.willGiftsOfThoseDyingIn(year), carriedBack);
        var ownGifts = gifts.ownLeft();
        facts.inPlanOrder(incomeByPerson).forEach((personId, income) -> {
            Money estate = estateGifts.getOrDefault(personId, Money.ZERO);
            var t5Slips = income.t5Slips();
            var t3Slips = income.t3Slips();
            var lines = withSlips(income.lines(), t5Slips, t3Slips);
            var rrifOnDeath = income.rrifPaidOnSpouseDeath();
            var tosi = within(
                    inputs.splitIncome()
                            .getOrDefault(personId, SplitDividends.NONE)
                            .plus(income.splitIncome()),
                    lines);
            var raisedWill = gifts.raisedWillGifts().get(personId);
            var medical = inputs.medicalByPatient().getOrDefault(personId, List.of());
            var back = carriedBack.getOrDefault(personId, CarriedBack.NONE);
            var businesses = income.withoutBusinesses()
                    ? List.<T2125Lines>of()
                    : facts.businessYears().lines(year, personId);
            var selfEmployedCpp = businesses.isEmpty()
                    ? TaxpayerIncome.SelfEmployedCpp.NONE
                    : roundPayroll.selfEmployedCpp(year, personId);
            var linesBuilder = lines.toBuilder()
                    .pensionIncome(lines.pensionIncome().plus(rrifOnDeath))
                    .eligibleDividends(lines.eligibleDividends().minus(tosi.eligible()))
                    .nonEligibleDividends(lines.nonEligibleDividends().minus(tosi.nonEligible()))
                    .otherIncome(lines.otherIncome().minus(tosi.other()))
                    .capitalLossesTransferred(income.capitalLossesTransferred());
            if (!businesses.isEmpty()) {
                linesBuilder
                        .grossBusinessIncome(businessSum(
                                businesses, PersonalTaxRequest.T2125.Type.BUSINESS, T2125Lines::grossIncome))
                        .businessIncome(
                                businessSum(businesses, PersonalTaxRequest.T2125.Type.BUSINESS, T2125Lines::netIncome))
                        .grossProfessionalIncome(businessSum(
                                businesses, PersonalTaxRequest.T2125.Type.PROFESSIONAL, T2125Lines::grossIncome))
                        .professionalIncome(businessSum(
                                businesses, PersonalTaxRequest.T2125.Type.PROFESSIONAL, T2125Lines::netIncome))
                        .grossCommissionIncome(businessSum(
                                businesses, PersonalTaxRequest.T2125.Type.COMMISSION, T2125Lines::grossIncome))
                        .commissionIncome(businessSum(
                                businesses, PersonalTaxRequest.T2125.Type.COMMISSION, T2125Lines::netIncome));
            }
            Money splitLastYear = splitPensionDeductionLastYear(inputs, personId);
            Money ownedAtDeath = withRightsOrThings ? rightsOrThings.owedAtDeath(year, personId) : Money.ZERO;
            var tuitionCarried = carriedIn.tuition(personId);
            var provTuitionCarried = carriedIn.provincialTuition(personId);
            var tuitionChildren = inputs.dependants().tuitionTransferredTo(personId);
            var nclCarried =
                    NetCapitalLosses.of(carriedIn.netCapitalLosses(personId)).plus(byYear(back.netCapital()));
            var nonCapCarried = withCarriedBack(carriedIn.nonCapitalLosses(personId), byYear(back.nonCapital()));
            var pre1986 = carriedIn.pre1986CapitalLossBalance(personId);
            var minTaxCarryover = Money.sum(carriedIn.minimumTax(personId).values());
            var totalOwnGifts = ownGifts.getOrDefault(personId, Money.ZERO)
                    .plus(Money.sum(carriedIn.ownGifts(personId).values()))
                    .plus(back.gifts())
                    .plus(estate);
            var giftClaim = gifts.claimHeld(personId, carriedBack, events.diesIn(personId, year));
            var advances = inputs.advancesPaid().getOrDefault(personId, WorkersBenefitAdvancesPaid.NONE);
            var homeBuyers = facts.homeBuyersAmount(year, personId);
            var usSocial = income.usSocialSecurityBenefits();
            boolean usBefore1996 = timeline.getPerson(personId).isUsSocialSecurityBenefitsSinceBefore1996();
            var byPayerT5 = byPayer(t5Slips);
            var byPayerT3 = byPayer(t3Slips);
            var death = events.deathIn(personId, year);
            var marriedMonths = MarriageInYear.splitMonths(
                    year, events.unionMonths(personId, year), death, events.spouseDeathIn(personId, year));
            boolean isWidowed = MarriageInYear.widowed(year, death, events.spouseDeathIn(personId, year));
            boolean isUnmarriedBeforeUnion = events.isCouple(year) && events.unionDateIn(personId, year) != null;
            var sepIncome = inputs.separationIncomes().get(personId);
            boolean diesNow = events.diesIn(personId, year);
            boolean diesSoon = diesNow || events.diesIn(personId, year.plusYears(1));
            boolean diesPreJuly = death != null && death.getMonthValue() < Month.JULY.getValue();
            boolean diesPreYearEnd =
                    death != null && death.isBefore(year.atMonth(Month.DECEMBER).atEndOfMonth());
            incomes.put(
                    personId,
                    TaxpayerIncome.builder()
                            .lawChanges(facts.lawChanges())
                            .province(timeline.getPerson(personId).provinceIn(year))
                            .age(TaxpayerIncome.ageAttained(
                                    year,
                                    timeline.getPerson(personId).getBirthDate(),
                                    diesNow ? events.getDeath(personId) : null))
                            .calendarYearEndAge(TaxpayerIncome.ageAtYearEnd(
                                    year, timeline.getPerson(personId).getBirthDate()))
                            .status(TaxpayerIncome.Status.builder()
                                    .marriedMonthsFactor(marriedMonths)
                                    .widowed(isWidowed)
                                    .unmarriedBeforeUnion(isUnmarriedBeforeUnion)
                                    .separationIncome(sepIncome)
                                    .diesThisYear(diesNow)
                                    .diesThisYearOrNext(diesSoon)
                                    .diesBeforeJuly(diesPreJuly)
                                    .diesBeforeYearEnd(diesPreYearEnd)
                                    .build())
                            .lines(linesBuilder.build())
                            .sources(
                                    byPayerT5.isEmpty() && byPayerT3.isEmpty() && businesses.isEmpty()
                                            ? TaxpayerIncome.Sources.NONE
                                            : TaxpayerIncome.Sources.builder()
                                                    .t5Slips(byPayerT5)
                                                    .t3Slips(byPayerT3)
                                                    .businesses(businesses)
                                                    .build())
                            .splitIncome(tosi)
                            .pension(
                                    income.rrifWithdrawals().isZero()
                                                    && rrifOnDeath.isZero()
                                                    && splitLastYear.isZero()
                                                    && income.cppDisabilityBenefits()
                                                            .isZero()
                                            ? TaxpayerIncome.Pension.NONE
                                            : TaxpayerIncome.Pension.builder()
                                                    .rrifPayments(income.rrifWithdrawals())
                                                    .eligible(rrifOnDeath)
                                                    .qualified(rrifOnDeath)
                                                    .splitDeductionLastYear(splitLastYear)
                                                    .cppDisabilityBenefits(income.cppDisabilityBenefits())
                                                    .build())
                            .usSocialSecurity(
                                    usSocial.isZero() && !usBefore1996
                                            ? TaxpayerIncome.UsSocialSecurity.NONE
                                            : TaxpayerIncome.UsSocialSecurity.builder()
                                                    .benefits(usSocial)
                                                    .sinceBefore1996(usBefore1996)
                                                    .build())
                            .deductions(TaxpayerIncome.Deductions.builder()
                                    .baseCppContributions(income.baseCppContributions())
                                    .enhancedCppContributions(income.enhancedCppContributions())
                                    .selfEmployedCpp(selfEmployedCpp)
                                    .eiPremiums(income.eiPremiums())
                                    .rrsp(income.rrspDeduction())
                                    .fhsa(income.fhsaDeduction())
                                    .carryingCharges(income.carryingCharges())
                                    .shareholderLoanRepaid(income.shareholderLoanRepaid())
                                    .build())
                            .taxableDeductions(
                                    nclCarried.isNone() && pre1986.isZero() && nonCapCarried.isEmpty()
                                            ? TaxpayerIncome.TaxableDeductions.NONE
                                            : TaxpayerIncome.TaxableDeductions.builder()
                                                    .netCapitalLosses(nclCarried)
                                                    .pre1986CapitalLossBalance(pre1986)
                                                    .nonCapitalLosses(nonCapCarried)
                                                    .build())
                            .tuition(
                                    tuitionCarried.isZero() && provTuitionCarried.isZero() && tuitionChildren.isEmpty()
                                            ? TaxpayerIncome.Tuition.NONE
                                            : TaxpayerIncome.Tuition.builder()
                                                    .carriedForward(tuitionCarried)
                                                    .provincialCarriedForward(provTuitionCarried)
                                                    .fromChildren(tuitionChildren)
                                                    .build())
                            .credits(TaxpayerIncome.Credits.builder()
                                    .disability(timeline.getPerson(personId).isDisabilityTaxCredit())
                                    .claimsDisabilityAmount(
                                            medical.stream()
                                                            .anyMatch(e -> e.getAmount()
                                                                            .isPositive()
                                                                    && e.getKind()
                                                                            .barsDisabilityAmount())
                                                    ? Boolean.FALSE
                                                    : null)
                                    .medicalExpenses(medical)
                                    .infirm(timeline.getPerson(personId).isInfirmIn(year))
                                    .supportsSpouse(facts.supporters().contains(personId))
                                    .ownGifts(totalOwnGifts)
                                    .estateGifts(estate)
                                    .workersBenefitAdvancesPaid(advances)
                                    .homeBuyersAmount(homeBuyers)
                                    .minimumTaxCarryover(minTaxCarryover)
                                    .giftedSecuritiesCapitalGains(income.giftedSecuritiesCapitalGains())
                                    .respAipAdditionalTax(income.respAipAdditionalTax())
                                    .build())
                            .separateReturns(
                                    ownedAtDeath.isZero() && raisedWill == null
                                            ? TaxpayerIncome.SeparateReturns.NONE
                                            : TaxpayerIncome.SeparateReturns.builder()
                                                    .rightsOrThings(ownedAtDeath)
                                                    .elected(
                                                            raisedWill == null
                                                                    ? null
                                                                    : raisedWill.rightsOrThingsElected())
                                                    .finalReturnClaims(
                                                            raisedWill == null ? null : raisedWill.finalReturnClaims())
                                                    .rightsOrThingsClaims(
                                                            raisedWill == null
                                                                    ? null
                                                                    : raisedWill.rightsOrThingsClaims())
                                                    .build())
                            .elections(
                                    !giftClaim.isGiven()
                                            ? TaxpayerIncome.Elections.NONE
                                            : TaxpayerIncome.Elections.builder()
                                                    .gifts(giftClaim)
                                                    .build())
                            .build());
        });
        return incomes;
    }

    /**
     * The person's split-pension deduction (T1 line 21000) on last year's committed returns, which an optimal split
     * keeps to where the least tax doesn't move it by more than a few cents (PensionSplitting.LeastTax): the plan's
     * first year, the opening's where last year's spouse is still this year's (s. 60.03(1) "pension transferee" (b));
     * none where their spouse this year isn't last year's transferee (line 11600): remarried, the split was with
     * another.
     */
    private Money splitPensionDeductionLastYear(YearInputs inputs, PersonId personId) {
        Year year = inputs.year();
        if (year.equals(timeline.getStartYear())) {
            return events.stillLastYearsSpouse(personId, year)
                    ? timeline.getPerson(personId).getOpening().getSplitPensionDeduction()
                    : Money.ZERO;
        }
        var lastYear = inputs.splitPensionsLastYear();
        var filed = lastYear.get(personId);
        var transferee = events.findSpouse(personId, year).map(lastYear::get);
        return filed != null
                        && transferee
                                .filter(t -> t.electedAmount().isPositive())
                                .isPresent()
                ? filed.deduction()
                : Money.ZERO;
    }

    private static Money businessSum(
            List<T2125Lines> businesses, PersonalTaxRequest.T2125.Type type, Function<T2125Lines, Money> field) {
        return businesses.stream().filter(b -> b.type() == type).map(field).collect(Money.summing());
    }

    private static Map<Year, Money> byYear(Map<LocalDate, Money> byEnd) {
        if (byEnd.isEmpty()) {
            return Map.of();
        }
        var years = new LinkedHashMap<Year, Money>();
        byEnd.forEach((end, loss) -> years.merge(Year.from(end), loss, Money::plus));
        return years;
    }

    /**
     * The non-capital loss balances carried in with those of later years carried back added, each a balance of its
     * loss year (s. 111(1)(a)), none at nil.
     */
    private static SortedMap<Year, Money> withCarriedBack(Map<Year, Money> carried, Map<Year, Money> carriedBack) {
        var balances = new TreeMap<>(carried);
        carriedBack.forEach((lossYear, loss) -> balances.merge(lossYear, loss, Money::plus));
        balances.values().removeIf(Money::isZero);
        return balances;
    }
}
