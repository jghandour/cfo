package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.*;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The personal tax calculator's requests for the household's years, from what the projection's year has: each person's
 * income, the household's claims and the carried-forward pools.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class PersonalTaxRequests {

    private final HouseholdTaxFacts facts;
    private final HouseholdReturns.RoundPayroll roundPayroll;

    PersonalTaxRequests(HouseholdTaxFacts facts) {
        this(facts, HouseholdReturns.RoundPayroll.NONE);
    }

    /**
     * What the year holds besides each person's income.
     *
     * @param pooledGifts       the gifts the household pools
     * @param ownGifts          each one's own gifts
     * @param giftsMadeByThem   of the pooled gifts, those each one dying in the year made (s. 118.1(1) "total
     *                          charitable gifts" (c)(i)(B))
     * @param giftsOfYearAfter  each one's gifts of the next year, their year of death, its final return carried back to
     *                          this year's pool
     * @param separationIncomes each of the people's income while married and not separated, for those who have one
     * @param lossCarrybacks    each one's T1A: the year's losses the plan carried back to the three years before
     */
    @Builder(toBuilder = true)
    record YearClaims(
            CarriedIn carriedIn,
            Money pooledGifts,
            Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> childCarePayments,
            Map<PersonId, Money> ownGifts,
            Map<PersonId, Money> giftsMadeByThem,
            Map<PersonId, Money> giftsOfYearAfter,
            List<ClaimedDependant> dependants,
            Function<Collection<PersonId>, List<PersonalTaxRequest.SeparationIncome>> separationIncomes,
            Map<PersonId, T1ALossCarryback> lossCarrybacks) {

        YearClaims {
            Objects.requireNonNull(carriedIn);
            Objects.requireNonNull(pooledGifts);
            childCarePayments = Map.copyOf(childCarePayments);
            ownGifts = Map.copyOf(ownGifts);
            giftsMadeByThem = Map.copyOf(giftsMadeByThem);
            giftsOfYearAfter = Map.copyOf(giftsOfYearAfter);
            dependants = List.copyOf(dependants);
            Objects.requireNonNull(separationIncomes);
            lossCarrybacks = Map.copyOf(lossCarrybacks);
        }
    }

    /**
     * Whether two alive in the year are each other's supporting person (ITA s. 63(3)): each "resided with the taxpayer
     * at any time during the year and at any time within 60 days after the end of the year", as spouses living
     * together (a plan has no other two living together): on some day of the year, and on some day of the 60 after it.
     */
    boolean supportingPersons(Year year, Collection<PersonId> people) {
        if (people.size() != 2) {
            return false;
        }
        var ids = List.copyOf(people);
        LocalDate next = year.plusYears(1).atDay(1);
        return togetherOnSomeDay(ids.get(0), ids.get(1), year.atDay(1), next.minusDays(1))
                && togetherOnSomeDay(ids.get(0), ids.get(1), next, next.plusDays(59));
    }

    /** Spouses on the first day, or on the day of a union of theirs within the days. */
    private boolean togetherOnSomeDay(PersonId a, PersonId b, LocalDate first, LocalDate last) {
        return Stream.concat(
                        Stream.of(first),
                        facts.events().unionDays(a, b).stream().filter(d -> !d.isBefore(first) && !d.isAfter(last)))
                .anyMatch(
                        d -> facts.events().findSpouseOn(a, d).filter(b::equals).isPresent());
    }

    /**
     * The weeks of the year the other couldn't care for the children (s. 63(2) C(i)): all of them where the other is
     * infirm (clause (B)), else those from a separation in the year to its end, living apart then and for 90 days from
     * it (clause (D)), where they're still each other's supporting person (living together again within 60 days after
     * the year). A plan has no student or confinement (clauses (A), (C)).
     */
    int weeksOtherCouldNotCare(Year year, PersonId id, Collection<PersonId> people) {
        var other = people.stream().filter(p -> !p.equals(id)).findFirst();
        if (other.isEmpty()) {
            return 0;
        }
        if (facts.timeline().getPerson(other.get()).isInfirmIn(year)) {
            return 52;
        }
        if (!supportingPersons(year, people)) {
            return 0;
        }
        LocalDate next = year.plusYears(1).atDay(1);
        return facts.events().separationsIn(year).stream()
                .filter(s -> Set.of(s.first(), s.second()).equals(Set.of(id, other.get())))
                .filter(s -> facts.events().findSpouseOn(id, next.minusDays(1)).isEmpty()
                        && apartFor90Days(id, other.get(), s.date()))
                .mapToInt(s -> (int) java.time.temporal.ChronoUnit.WEEKS.between(s.date(), next))
                .max()
                .orElse(0);
    }

    private boolean apartFor90Days(PersonId a, PersonId b, LocalDate separated) {
        return facts.events().unionDays(a, b).stream()
                .noneMatch(d -> d.isAfter(separated) && d.isBefore(separated.plusDays(90)));
    }

    /** The one of the couple the plan elects as the higher income for child care where incomes are equal. */
    @Nullable
    PersonId electedHigherIncome(Year year, Collection<PersonId> people) {
        if (!supportingPersons(year, people)) {
            return null;
        }
        return people.stream()
                .filter(id -> facts.timeline().getPerson(id).isChildCareElectedHigherIncome())
                .findFirst()
                .orElse(null);
    }

    /**
     * The personal tax calculator's request that gives the year's tax on {@code incomes}, in the year's dollars, for the
     * people alive in it, a dependant only some of them may claim with who (one no one alive may claim changes no one's
     * tax, so isn't sent); the run's inflation its rate, or its prices where some years have a rate of their own (a
     * stress case's path).
     */
    PersonalTaxRequest request(
            Year year,
            Map<PersonId, TaxpayerIncome> incomes,
            Map<PersonId, T1Step6> step6,
            Map<PersonId, WorkersBenefitAdvancesPaid> advances,
            YearClaims claims) {
        var indexation = facts.market().indexation();
        var wages = facts.market().wages();
        var alive = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((personId, i) -> {
            if (facts.events().isAlive(personId, year)) {
                alive.put(personId, i);
            }
        });
        boolean supporting = supportingPersons(year, alive.keySet());
        var request = PersonalTaxRequest.builder()
                .year(year)
                .inflationRate(indexation.rate())
                .prices(indexation.findRate().isPresent() ? null : InflationIndexRequest.of(indexation))
                .wages(wages.equals(indexation) ? null : InflationIndexRequest.of(wages))
                .lawChanges(facts.lawChanges())
                .couple(facts.events().isCouple(year))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(splitting(year, alive.keySet()))
                        .build())
                .monthsMarried(alive.keySet().stream()
                        .findFirst()
                        .map(id -> facts.events().unionMonths(id, year))
                        .orElse(12))
                .unionDate(
                        alive.size() == 2 && facts.events().isCouple(year)
                                ? facts.events()
                                        .unionDateIn(alive.keySet().iterator().next(), year)
                                : null)
                // s. 118(1)(a) C.1 reads them only for two living separate and apart at the year's end, not for two
                // who separated and reconciled in it
                .netIncomesBeforeSeparation(
                        alive.size() == 2 && !facts.events().isCouple(year)
                                ? claims.separationIncomes().apply(alive.keySet())
                                : List.of())
                .donations(claims.pooledGifts())
                .supportingPersons(alive.size() == 2 ? supporting : null)
                .childCareElectedHigherIncomeId(electedHigherIncome(year, alive.keySet()))
                .donationsCarriedForward(claims.carriedIn().donations());
        var includedDependants = new LinkedHashSet<PersonId>();
        var requestDependants = new ArrayList<PersonalTaxRequest.Dependant>();
        for (var d : claims.dependants()) {
            dependant(d, alive.keySet()).ifPresent(reqDep -> {
                requestDependants.add(reqDep);
                reqDep.findId().ifPresent(includedDependants::add);
            });
        }
        boolean couple = alive.size() == 2 && facts.events().isCouple(year);
        var yearContext = YearContext.builder()
                .year(year)
                .step6(step6)
                .advances(advances)
                .claims(claims)
                .includedDependants(includedDependants)
                .couple(couple)
                .aliveIds(alive.keySet())
                .build();
        var requestPeople = new ArrayList<PersonalTaxRequest.Taxpayer>(alive.size());
        alive.forEach((personId, i) -> requestPeople.add(taxpayer(personId, i, yearContext)
                .withWeeksSupportingPersonUnavailable(weeksOtherCouldNotCare(year, personId, alive.keySet()))
                .withLossCarryback(claims.lossCarrybacks().get(personId))));
        request.people(requestPeople);
        request.dependants(requestDependants);
        return request.build();
    }

    @Builder(toBuilder = true)
    private record YearContext(
            Year year,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, T1Step6> step6,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, WorkersBenefitAdvancesPaid> advances,

            YearClaims claims,

            @SharedMutable("transient read-once parameter record")
            Set<PersonId> includedDependants,

            boolean couple,

            @SharedMutable("transient read-once parameter record")
            Set<PersonId> aliveIds) {

        YearContext {
            Objects.requireNonNull(year);
            Objects.requireNonNull(step6);
            Objects.requireNonNull(advances);
            Objects.requireNonNull(claims);
            Objects.requireNonNull(includedDependants);
            Objects.requireNonNull(aliveIds);
        }
    }

    /**
     * The year's pension split; none where it names a giver not alive in the year, from whom nothing moves (the returns
     * split only between those alive), as the calculator takes only a giver among its people.
     */
    private PensionSplitting splitting(Year year, Set<PersonId> alive) {
        var splitting = facts.splitting(year);
        return splitting.findPensionerId().filter(id -> !alive.contains(id)).isPresent()
                ? PensionSplitting.NOT_ELECTED
                : splitting;
    }

    private PersonalTaxRequest.Taxpayer taxpayer(PersonId personId, TaxpayerIncome income, YearContext ctx) {
        Year year = ctx.year();
        @Nullable T1Step6 step6 = ctx.step6().get(personId);
        var advances = ctx.advances().getOrDefault(personId, WorkersBenefitAdvancesPaid.NONE);
        var claims = ctx.claims();
        var allowedMedicalPayers = ctx.couple() ? ctx.aliveIds() : Set.of(personId);
        var medicalExpenses = income.credits().medicalExpenses().stream()
                .filter(e -> allowedMedicalPayers.contains(e.getPayerId()))
                .toList();
        var childCarePayments = claims.childCarePayments().getOrDefault(personId, List.of()).stream()
                .filter(cp -> ctx.includedDependants().contains(cp.getDependantId()))
                .toList();
        var lines = income.lines();
        var carriedIn = claims.carriedIn();
        var ownCarriedForward = carriedIn.ownGifts(personId);
        Money giftsOfYearAfter = claims.giftsOfYearAfter().getOrDefault(personId, Money.ZERO);
        if (giftsOfYearAfter.isPositive()) {
            // A final return's gifts carried back: the person's own in the year before's pool, the newest (s. 118.1(1)
            // "total charitable gifts" (c)(i)(B), s. 118.1(2.1)).
            var with = new TreeMap<>(ownCarriedForward);
            with.merge(year.plusYears(1), giftsOfYearAfter, Money::plus);
            ownCarriedForward = with;
        }
        var sources = income.sources();
        var splitIncome = income.splitIncome();
        var pension = income.pension();
        var usSocialSecurity = income.usSocialSecurity();
        var deductions = income.deductions();
        var taxableDeductions = income.taxableDeductions();
        var tuition = income.tuition();
        var credits = income.credits();
        var separateReturns = income.separateReturns();
        var status = income.status();
        Money slipForeignIncome = sources.t5Slips().stream()
                .map(T5Slip::getForeignIncome)
                .collect(Money.summing())
                .plus(sources.t3Slips().stream()
                        .map(T3Slip::getForeignNonBusinessIncome)
                        .collect(Money.summing()));
        Money slipForeignTax = sources.t5Slips().stream()
                .map(T5Slip::getForeignTaxPaid)
                .collect(Money.summing())
                .plus(sources.t3Slips().stream()
                        .map(T3Slip::getForeignNonBusinessIncomeTaxPaid)
                        .collect(Money.summing()));
        var businesses = facts.businessYears().forms(year, personId);
        var t4s = roundPayroll.t4s(year, personId);
        boolean sendT4Slips = !businesses.isEmpty() && !t4s.isEmpty();
        var t4Slips = sendT4Slips
                ? t4s.stream()
                        .map(t4 -> PersonalTaxRequest.T4Slip.builder()
                                .cpp(t4.slip().cpp())
                                .secondAdditionalCpp(t4.slip().secondAdditionalCpp())
                                .eiPremiums(t4.slip().eiPremiums())
                                .insurableEarnings(t4.slip().insurableEarnings())
                                .pensionableEarnings(t4.slip().pensionableEarnings())
                                .build())
                        .toList()
                : List.<PersonalTaxRequest.T4Slip>of();
        var cppElectedToStop = businesses.isEmpty()
                ? null
                : roundPayroll
                        .findCppElectedToStop(personId)
                        .filter(m -> !Year.from(m).isAfter(year))
                        .orElse(null);
        var cppFirstPayment = businesses.isEmpty()
                ? null
                : roundPayroll
                        .findCppRetirementPensionFirstPayment(personId)
                        .filter(m -> !Year.from(m).isAfter(year))
                        .orElse(null);
        return PersonalTaxRequest.Taxpayer.builder()
                .id(personId)
                .name(facts.timeline().getPerson(personId).getName())
                .province(income.province())
                .birthDate(facts.timeline().getPerson(personId).getBirthDate())
                .employmentIncome(lines.employmentIncome())
                .employmentIncomeOwedAtDeath(separateReturns.rightsOrThings())
                .unionDues(deductions.unionDues())
                .businesses(businesses)
                .t4Slips(t4Slips)
                .cppElectedToStop(cppElectedToStop)
                .cppRetirementPensionFirstPayment(cppFirstPayment)
                .selfEmployedContributionsLastYear(roundPayroll
                        .selfEmployedCpp(year.minusYears(1), personId)
                        .payable())
                .selfEmployedContributionsYearBefore(roundPayroll
                        .selfEmployedCpp(year.minusYears(2), personId)
                        .payable())
                .finalReturnClaims(separateReturns.finalReturnClaims())
                .rightsOrThingsReturn(
                        separateReturns.elected() == null
                                ? null
                                : PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .elected(separateReturns.elected())
                                        .claims(separateReturns.rightsOrThingsClaims())
                                        .build())
                .payDeductions(
                        !sendT4Slips && lines.employmentIncome().isPositive()
                                ? PersonalTaxRequest.PayDeductions.builder()
                                        .baseCppContributions(deductions.baseCppContributions())
                                        .enhancedCppContributions(deductions.enhancedCppContributions())
                                        .eiPremiums(deductions.eiPremiums())
                                        .build()
                                : null)
                .pensionPlanIncome(pension.qualified())
                .rrifPayments(pension.rrifPayments())
                .splitPensionDeductionLastYear(pension.splitDeductionLastYear())
                .interestAndInvestmentIncome(lines.interestAndInvestmentIncome()
                        .minus(slipForeignIncome)
                        .atLeastZero())
                .foreignNonBusinessIncome(lines.foreignNonBusinessIncome()
                        .minus(slipForeignIncome)
                        .atLeastZero())
                .foreignNonBusinessTaxPaid(
                        lines.foreignNonBusinessTaxPaid().minus(slipForeignTax).atLeastZero())
                .rentalIncome(lines.rentalIncome())
                .rrspIncome(lines.rrspIncome())
                .fhsaIncome(lines.fhsaIncome() == null ? Money.ZERO : lines.fhsaIncome())
                .fhsaOtherIncome(lines.fhsaOtherIncome() == null ? Money.ZERO : lines.fhsaOtherIncome())
                .otherIncome(lines.otherIncome().plus(splitIncome.other()))
                .netFederalSupplements(lines.netFederalSupplements())
                .cppBenefits(lines.cppBenefits())
                .oasPension(lines.oasPension())
                .t5Slips(sources.t5Slips())
                .t3Slips(sources.t3Slips())
                .splitEligibleDividends(splitIncome.eligible())
                .splitNonEligibleDividends(splitIncome.nonEligible())
                .splitOtherIncome(splitIncome.other())
                .sharesGainOrLoss(lines.sharesGainOrLoss())
                .realEstateGainOrLoss(lines.realEstateGainOrLoss())
                .bondsGainOrLoss(lines.bondsGainOrLoss())
                .personalUseGain(lines.personalUseGain())
                .slipCapitalGains(lines.slipCapitalGains())
                .trustCapitalGains(lines.trustCapitalGains())
                .giftedSecuritiesCapitalGains(credits.giftedSecuritiesCapitalGains())
                .capitalLossesTransferred(
                        income.lines().findCapitalLossesTransferred().orElse(Money.ZERO))
                .terminalLossTransferred(deductions.terminalLossTransferred())
                .rentalTerminalLossTransferred(deductions.rentalTerminalLossTransferred())
                .netCapitalLosses(taxableDeductions.netCapitalLosses().balances())
                .nonCapitalLosses(taxableDeductions.nonCapitalLosses())
                .pre1986CapitalLossBalance(carriedIn.pre1986CapitalLossBalance(personId))
                .rrspDeduction(deductions.rrsp())
                .fhsaDeduction(deductions.fhsa())
                .respAipAdditionalTax(credits.respAipAdditionalTax())
                .carryingCharges(deductions.carryingCharges())
                .foreignCarryingCharges(deductions.foreignCarryingCharges())
                .shareholderLoanRepaid(deductions.shareholderLoanRepaid())
                .minimumTaxCarriedForward(carriedIn.minimumTax(personId))
                .tuitionCarriedForward(carriedIn.tuition(personId))
                .provincialTuitionCarriedForward(carriedIn.provincialTuition(personId))
                .tuitionTransfersFromChildren(tuition.fromChildren())
                .incomeTaxDeducted(step6 == null ? Money.ZERO : step6.incomeTaxDeducted())
                .cppOverpayment(step6 == null ? Money.ZERO : step6.cppOverpayment())
                .eiOverpayment(step6 == null ? Money.ZERO : step6.eiOverpayment())
                .instalmentsPaid(step6 == null ? Money.ZERO : step6.instalmentsPaid())
                .basicAdvancedWorkersBenefit(advances.basic())
                .advancedWorkersBenefitDisabilitySupplement(advances.disabilitySupplement())
                .dateOfDeath(
                        facts.events().diesIn(personId, year) ? facts.events().getDeath(personId) : null)
                .disability(credits.disability())
                .claimsDisabilityAmount(credits.claimsDisabilityAmount())
                .homeBuyersAmount(credits.homeBuyersAmount())
                .medicalExpenses(medicalExpenses)
                .childCarePayments(childCarePayments)
                .infirm(credits.infirm())
                .supportsSpouse(credits.supportsSpouse())
                .cppDisabilityBenefits(pension.cppDisabilityBenefits())
                .usSocialSecurityBenefits(usSocialSecurity.benefits())
                .usSocialSecurityBenefitsSinceBefore1996(usSocialSecurity.sinceBefore1996())
                .ownGifts(claims.ownGifts().getOrDefault(personId, Money.ZERO))
                .ownGiftsCarriedForward(ownCarriedForward)
                .giftsMadeByThem(claims.giftsMadeByThem().getOrDefault(personId, Money.ZERO))
                .estateGifts(credits.estateGifts())
                .giftsClaimed(income.findGiftsClaimed().orElse(null))
                .diesNextYear(status.diesThisYearOrNext() && !status.diesThisYear())
                .build()
                .withAgeIn(year);
    }

    /**
     * The household's returns as at the start: each taxpayer's name, birth date, province, losses and minimum tax
     * carried forward, last year's net tax owing and split-pension deduction, a death in the year and disability
     * credit, whether they're a couple, the dependants born by then at their age that year, the plan's inflation and
     * pension splitting. The year's amounts are the page's.
     */
    static PersonalTaxRequest pageRequest(DatedPlan dated) {
        var plan = dated.request();
        Year year = Year.from(plan.getStartDate());
        var request = PersonalTaxRequest.builder()
                .year(year)
                .inflationRate(plan.getAssumptions().getInflationRate())
                .couple(dated.events().isCouple(year))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(plan.getPensionIncomeSplitting())
                        .build());
        var taxpayers =
                new ArrayList<PersonalTaxRequest.Taxpayer>(plan.getTaxpayers().size());
        plan.getTaxpayers()
                .forEach(person -> taxpayers.add(PersonalTaxRequest.Taxpayer.builder()
                        .id(person.getId())
                        .name(person.getName())
                        .province(person.provinceIn(year))
                        .birthDate(person.getBirthDate())
                        .netCapitalLosses(person.getOpening().getNetCapitalLosses())
                        .nonCapitalLosses(person.getOpening().getNonCapitalLosses())
                        .pre1986CapitalLossBalance(person.getOpening().getPre1986CapitalLossBalance())
                        .splitPensionDeductionLastYear(
                                dated.events().stillLastYearsSpouse(person.getId(), year)
                                        ? person.getOpening().getSplitPensionDeduction()
                                        : Money.ZERO)
                        .minimumTaxCarriedForward(person.getOpening().getMinimumTaxCarryover())
                        .tuitionCarriedForward(person.getOpening().getTuitionCarriedForward())
                        .provincialTuitionCarriedForward(person.getOpening().getProvincialTuitionCarriedForward())
                        .netTaxOwingLastYear(person.getOpening().getNetTaxOwing())
                        .netTaxOwingYearBefore(
                                person.getOpening().findNetTaxOwingYearBefore().orElse(Money.ZERO))
                        .instalmentBasesLastYear(
                                person.getOpening().findInstalmentBases().orElse(InstalmentBases.NONE))
                        .dateOfDeath(
                                dated.events().diesIn(person.getId(), year)
                                        ? dated.events().getDeath(person.getId())
                                        : null)
                        .disability(person.isDisabilityTaxCredit())
                        .infirm(person.isInfirmIn(year))
                        .supportsSpouse(plan.supportsSpouse(person.getId()))
                        .build()));
        request.people(taxpayers);
        var people = plan.getTaxpayers().stream().map(Taxpayer::getId).toList();
        var dependants = new ArrayList<PersonalTaxRequest.Dependant>();
        for (var d : ClaimedDependants.in(year, plan.getDependants(), plan.getTaxpayers(), dated.events())) {
            dependant(d, people).ifPresent(dependants::add);
        }
        request.dependants(dependants);
        return request.build();
    }

    /**
     * A dependant as a request of {@code people} takes them, with those of them who may claim them in the request's
     * order (docs/model/conventions.md, Ties between elections; all of them: none named); none where none of them may (a dependant no one in the request may claim
     * changes no one's tax).
     */
    private static Optional<PersonalTaxRequest.Dependant> dependant(ClaimedDependant d, Collection<PersonId> people) {
        var claimants = people.stream().filter(d.claimants()::contains).toList();
        if (claimants.isEmpty()) {
            return Optional.empty();
        }
        var allowed = Set.copyOf(claimants);
        var medical = d.medicalExpenses().stream()
                .filter(e -> allowed.contains(e.getPayerId()))
                .toList();
        return Optional.of(PersonalTaxRequest.Dependant.builder()
                .id(d.id())
                .age(d.age())
                .type(d.type())
                .netIncome(d.netIncome())
                .disabilityTaxCredit(d.disabilityTaxCredit())
                .infirm(d.infirm())
                .medicalExpenses(medical)
                .claimantIds(claimants.size() == people.size() ? List.of() : claimants)
                .notEligibleDependantClaimantIds(Optional.ofNullable(d.eligibleDependantClaimants())
                        .map(ids -> claimants.stream()
                                .filter(id -> !ids.contains(id))
                                .toList())
                        .orElse(List.of()))
                .eligibleIndividualId(d.eligibleIndividual())
                .build());
    }
}
