package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.personal.tax.SplitPensionReturns.Filed;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each return from its forms ({@link T1Return}, {@link T3Return}) on reference/tax/personal/{year}, a year after the
 * latest published indexed ({@link Indexable#indexed}); above the forms, the household's returns as its elections
 * stand. Given a year, it only files: what the year leaves out is refused, or, on its {@link #choosing} copy, asked of
 * {@link ElectingPersonalTaxEngine}'s rules (docs/model/personal-tax.md, How it works).
 */
class DefaultPersonalTaxEngine implements PersonalTaxEngine {

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final ByProvince<ProvincialTax> provinces;

    private final TaxPayments taxPayments;
    private final TablesByYear tablesUsed = new TablesByYear();

    private final T1Return t1;
    private final T3Return t3;
    private final HouseholdClaims claims;
    private final Choosing choosing;
    private final SplitPensionReturns split;
    private final RightsOrThingsReturns rightsOrThings;
    private final CarryForwards carryForwards;

    DefaultPersonalTaxEngine(
            IndexedByYear<TaxTables.Federal> federalTables,
            ByProvince<ProvincialTax> provinces,
            ByProvince<ProvincialTrustTax> trusts,
            TaxPayments taxPayments) {
        this.federalTables = federalTables;
        this.provinces = provinces;
        this.taxPayments = taxPayments;
        t1 = new T1Return(federalTables, provinces);
        t3 = new T3Return(federalTables, provinces, trusts);
        claims = new HouseholdClaims(federalTables, provinces);
        choosing = Choosing.REFUSED;
        var work = new Parts();
        split = new SplitPensionReturns(federalTables, claims, choosing);
        rightsOrThings = new RightsOrThingsReturns(
                federalTables,
                provinces,
                claims,
                split,
                new SeparateReturnLimits(federalTables, provinces, work),
                work);
        carryForwards = new CarryForwards(federalTables);
    }

    private DefaultPersonalTaxEngine(DefaultPersonalTaxEngine pure, Choosing choosing) {
        federalTables = pure.federalTables;
        provinces = pure.provinces;
        taxPayments = pure.taxPayments;
        t1 = pure.t1;
        t3 = pure.t3;
        claims = pure.claims;
        this.choosing = choosing;
        var work = new Parts();
        split = new SplitPensionReturns(federalTables, claims, choosing);
        rightsOrThings = new RightsOrThingsReturns(
                federalTables,
                provinces,
                claims,
                split,
                new SeparateReturnLimits(federalTables, provinces, work),
                work);
        carryForwards = pure.carryForwards;
    }

    /** {@link T1Return#lineNoise}. */
    WorkingMoney lineNoise(Province province) {
        return t1.lineNoise(province);
    }

    /** {@link T1Return#lineNoiseWithClaims}. */
    WorkingMoney lineNoiseWithClaims(Province province) {
        return t1.lineNoiseWithClaims(province);
    }

    /** {@link ProvincialTax#solverBounds}. */
    PersonalTaxCalculator.ProvincialSolverBounds solverBounds(Province province) {
        return t1.provincial(province).solverBounds();
    }

    /** The year's returns, each worked once, by this engine's {@link Choosing}. */
    YearReturns returns(Year year, InflationIndex inflation) {
        return new YearReturns(t1, choosing, year, inflation);
    }

    /** What the engine's parts ask back of it: the year's returns, a return, a filing. One per engine. */
    private final class Parts implements RightsOrThingsReturns.Work {

        @Override
        public YearReturns returns(Year year, InflationIndex inflation) {
            return DefaultPersonalTaxEngine.this.returns(year, inflation);
        }

        @Override
        public PersonalTax tax(Year year, TaxpayerIncome income, InflationIndex inflation) {
            return DefaultPersonalTaxEngine.this.tax(year, income, inflation);
        }

        @Override
        public Filed filed(
                FilingYear year,
                Map<PersonId, TaxpayerIncome> incomes,
                HouseholdClaims.SeparateReturns separate,
                YearReturns returns) {
            return DefaultPersonalTaxEngine.this.filed(year, incomes, separate, returns);
        }
    }

    /** This engine filing with {@code rules} where a year leaves an election out: the electing engine's. */
    DefaultPersonalTaxEngine choosing(Choosing rules) {
        return new DefaultPersonalTaxEngine(this, rules);
    }

    @Override
    public InstalmentReminder instalmentReminder(
            Year year, PersonalTax tax, Money incomeTaxDeducted, Money netTaxOwingLastYear, LocalDate dateOfDeath) {
        return instalmentReminder(
                year,
                InstalmentReminder.Facts.builder()
                        .instalmentBases(tax.instalmentBases())
                        .netTaxOwing(tax.netTaxOwing(incomeTaxDeducted))
                        .netTaxOwingLastYear(netTaxOwingLastYear)
                        .dateOfDeath(dateOfDeath)
                        .selfEmployedContributions(tax.selfEmployedCppPayable())
                        .build());
    }

    /**
     * The no-calculation option on net tax owing, CRA's reminders (s. 161(4.01)(d)), and the prior-year option
     * (s. 156(1)(a)(ii)), with CPP contributions on self-employed earnings (CPP Act ss. 33(3), 34(4)(d)), sent where
     * either preceding year of next year's is over the threshold (s. 156.1(2)(b)) and a day is left before the death
     * (s. 156.1(3)).
     */
    @Override
    public InstalmentReminder instalmentReminder(Year year, InstalmentReminder.Facts facts) {
        Year next = year.plusYears(1);
        var instalmentsFacts = Instalments.Facts.builder()
                .lastYear(facts.instalmentBases())
                .lastYearNetTaxOwing(facts.netTaxOwing())
                .yearBeforeNetTaxOwing(facts.netTaxOwingLastYear())
                .dateOfDeath(facts.dateOfDeath())
                .contributionsLastYear(facts.selfEmployedContributions())
                .contributionsYearBefore(facts.selfEmployedContributionsLastYear())
                .build();
        var due = taxPayments.instalments(next, instalmentsFacts);
        boolean hasContributions = !due.instalments().isEmpty()
                && (facts.selfEmployedContributions().isPositive()
                        || facts.selfEmployedContributionsLastYear().isPositive());
        int count = hasContributions
                ? (facts.dateOfDeath().isAfter(next.atMonth(12).atDay(31))
                        ? due.instalments().size()
                        : taxPayments.instalmentDueDatesIn(next).size())
                : 0;
        InstalmentReminder.Contributions firstHalfContrib = null;
        InstalmentReminder.Contributions secondHalfContrib = null;
        var items =
                new ArrayList<InstalmentReminder.Instalment>(due.instalments().size());
        for (var i : due.instalments()) {
            InstalmentReminder.Contributions contrib = null;
            if (hasContributions) {
                if (i.dueDate().getMonthValue() <= 6) {
                    if (firstHalfContrib == null) {
                        firstHalfContrib = InstalmentReminder.contributions(
                                true,
                                count,
                                facts.selfEmployedContributions(),
                                facts.selfEmployedContributionsLastYear());
                    }
                    contrib = firstHalfContrib;
                } else {
                    if (secondHalfContrib == null) {
                        secondHalfContrib = InstalmentReminder.contributions(
                                false,
                                count,
                                facts.selfEmployedContributions(),
                                facts.selfEmployedContributionsLastYear());
                    }
                    contrib = secondHalfContrib;
                }
            }
            items.add(InstalmentReminder.Instalment.builder()
                    .dueDate(i.dueDate())
                    .paymentDate(i.paymentDate())
                    .reminders(i.reminders())
                    .priorYear(i.priorYear())
                    .contributions(contrib)
                    .build());
        }
        return InstalmentReminder.builder()
                .year(next)
                .netTaxOwing(facts.netTaxOwing())
                .sent(due.precedingYearsOverThreshold() && !items.isEmpty())
                .instalments(items)
                .build();
    }

    /** The trust's return, for {@link ElectingPersonalTaxEngine}'s electing T3. */
    T3Return t3Return() {
        return t3;
    }

    IndexedByYear<TaxTables.Federal> federalTables() {
        return federalTables;
    }

    HouseholdClaims claims() {
        return claims;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, federalTables::used, provinces.all(), ProvincialTax::tablesUsed);
    }

    @Override
    public ProvincialTrustSolverBounds trustSolverBounds(Province province) {
        return t3.solverBounds(province);
    }

    @Override
    public PersonalTax tax(Year year, TaxpayerIncome income, InflationIndex inflation) {
        return returns(year, inflation).withMarginalRate(split.placed(year, income.dividendsFromSlips(), inflation));
    }

    /** Incomes with s. 63 child care deductions and dependants with T778 Part A care amounts (s. 118.3(1) C(a)). */
    @Builder
    record WithChildCare(Map<PersonId, TaxpayerIncome> incomes, List<ClaimedDependant> dependants) {

        WithChildCare {
            incomes = Maps.copyOf(incomes);
            dependants = List.copyOf(dependants);
        }
    }

    WithChildCare withChildCare(
            Year year,
            Map<PersonId, TaxpayerIncome> incomes,
            ChildCare childCare,
            List<ClaimedDependant> dependants,
            Map<PersonId, Money> withoutIt,
            InflationIndex inflation) {
        if (!childCare.hasPayments()) {
            return WithChildCare.builder()
                    .incomes(incomes)
                    .dependants(dependants)
                    .build();
        }
        var written = fromSlips(incomes);
        var earned = new LinkedHashMap<PersonId, Money>();
        written.forEach((id, income) -> earned.put(
                id,
                ChildCareDeductions.earnedIncome(
                        income.lines().employmentIncome(),
                        income.businessIncomes(),
                        income.pension().cppDisabilityBenefits())));
        boolean supporting = incomes.size() == 2 && childCare.supportingPersons();
        var federal = federalTables.forYear(year, inflation);
        var result = ChildCareDeductions.of(
                federal, childCare, dependants, supporting, earned, supporting ? withoutIt : Map.of());
        var deductions = result.deductions();
        var t778Lines = result.lines();
        var claimed = new LinkedHashMap<PersonId, TaxpayerIncome>();
        written.forEach((id, income) -> claimed.put(
                id,
                income.toBuilder()
                        .deductions(income.deductions().toBuilder()
                                .childCare(deductions.getOrDefault(id, Money.ZERO))
                                .t778(t778Lines.get(id))
                                .build())
                        .credits(supporting ? income.credits().withChildCareSupportingPerson(true) : income.credits())
                        .build()));
        var paidForChild = result.paidForChild();
        List<ClaimedDependant> updatedDependants = dependants;
        if (!paidForChild.isEmpty()) {
            var list = new ArrayList<ClaimedDependant>(dependants.size());
            for (var d : dependants) {
                Money care = d.id() == null ? Money.ZERO : paidForChild.getOrDefault(d.id(), Money.ZERO);
                list.add(care.isPositive() ? d.withCareExpenses(d.careExpenses().plus(care)) : d);
            }
            updatedDependants = List.copyOf(list);
        }
        return WithChildCare.builder()
                .incomes(claimed)
                .dependants(updatedDependants)
                .build();
    }

    /**
     * @throws IllegalArgumentException where an election the trust can make is left out: {@link
     *     ElectingPersonalTaxEngine} chooses it
     */
    @Override
    public GraduatedRateEstateTax graduatedRateEstate(Year year, EstateIncome income, InflationIndex inflation) {
        return t3.tax(year, Elected.of(income, EstateIncome.ELECTIONS), inflation);
    }

    @Override
    public GraduatedRateEstateTax graduatedRateEstate(
            Year year, Elected<EstateIncome> income, InflationIndex inflation) {
        return t3.tax(year, income, inflation);
    }

    @Override
    public Household householdReturns(HouseholdYear year) {
        return householdReturns(FilingYear.of(year), null).household();
    }

    @Override
    public FiledYear householdReturns(FilingYear year, @Nullable FilingYear withoutChildCare) {
        var childCare = year.childCare();
        if (childCare == null || !childCare.hasPayments()) {
            return filed(Elected.of(year.withChildCare(null), FilingYear.ELECTIONS));
        }
        boolean supporting = year.incomes().size() == 2 && childCare.supportingPersons();
        Map<PersonId, Money> withoutIt = Map.of();
        if (supporting) {
            var pass1 = (withoutChildCare == null ? year : withoutChildCare).withChildCare(null);
            withoutIt = ChildCareDeductions.incomes(
                    filed(Elected.of(pass1, FilingYear.ELECTIONS)).household().taxes());
        }
        var withDeductions =
                withChildCare(year.year(), year.incomes(), childCare, year.dependants(), withoutIt, year.inflation());
        return filed(Elected.of(
                year.withIncomes(withDeductions.incomes())
                        .withDependants(withDeductions.dependants())
                        .withChildCare(null),
                FilingYear.ELECTIONS));
    }

    /**
     * The year's returns, every election given, and the year as filed.
     *
     * @throws IllegalArgumentException where a filing the year makes leaves its claimants out
     */
    FiledYear filed(Elected<FilingYear> elected) {
        return filings(elected.request(), null);
    }

    /**
     * The household's returns as its elections stand: each death's rights or things (s. 70(2)) on the final return, or
     * on a separate return with its own personal credits where its legal representative elected it, that return's tax
     * the deceased's rightsOrThingsTax beside their final return's.
     */
    Household householdReturns(Elected<FilingYear> elected) {
        return householdReturns(elected, null);
    }

    /** @param unclaimed the year's {@link #unclaimed} filing, where already filed */
    Household householdReturns(Elected<FilingYear> elected, RightsOrThingsReturns.@Nullable Unclaimed unclaimed) {
        return filings(elected.request(), unclaimed).household();
    }

    /**
     * A year's returns, the year as filed, and who claims what in its filing.
     *
     * @param claimants null where there are no returns
     */
    @Builder(toBuilder = true)
    record FiledYear(Household household, FilingYear year, HouseholdClaims.@Nullable Claimants claimants) {}

    /**
     * The year's returns, each filing's claims as the incomes and dependants give them; those they leave out refused,
     * or on the {@link #choosing} copy chosen by the electing engine's rules. A separate return of rights or things'
     * gifts claim is refused here, from the year as given: the year's filing with every shared amount on the final
     * return ({@link #unclaimed}) files it without its claims.
     *
     * @param unclaimed the year's {@link #unclaimed} filing, where already filed
     */
    FiledYear filings(FilingYear year, RightsOrThingsReturns.@Nullable Unclaimed unclaimed) {
        return filings(year, unclaimed, returns(year.year(), year.inflation()));
    }

    FiledYear filings(FilingYear year, RightsOrThingsReturns.@Nullable Unclaimed unclaimed, YearReturns returns) {
        for (var income : year.incomes().values()) {
            if (income.rules() == null && !FilingYear.givesSeparateReturnGifts(year.donations(), income)) {
                throw new ElectionNotGiven(ReturnRules.SEPARATE_RETURN_GIFTS);
            }
        }
        if (year.owingRightsOrThings().isEmpty()) {
            var filed = filed(year, fromSlips(year.incomes()), HouseholdClaims.SeparateReturns.NONE, returns);
            return FiledYear.builder()
                    .household(withMedicalExpenseSupplement(year, filed.household()))
                    .year(year)
                    .claimants(filed.claimants())
                    .build();
        }
        var filed =
                rightsOrThings.sharedAsClaimed(year, unclaimed == null ? unclaimed(year, returns) : unclaimed, returns);
        return filed.toBuilder()
                .household(withMedicalExpenseSupplement(year, filed.household()))
                .build();
    }

    /**
     * The returns with the refundable medical expense supplement each deems paid (s. 122.51(2)), worked once every
     * return of the year is filed, D the final return's s. 118.2(1) formula amount alone. It changes nothing on them.
     */
    private Household withMedicalExpenseSupplement(FilingYear year, Household household) {
        var worksheets = MedicalExpenseSupplement.supplements(
                federalTables.forYear(year.year(), year.inflation()),
                household.taxes(),
                household.claimed(),
                year.couple());
        if (worksheets.isEmpty()) {
            return household;
        }
        var taxes = new LinkedHashMap<>(household.taxes());
        worksheets.forEach((id, lines) -> taxes.computeIfPresent(
                id,
                (_, tax) -> tax.toBuilder()
                        .medicalExpenseSupplement(lines.supplement().isPositive() ? lines.supplement() : null)
                        .line45200Worksheet(lines)
                        .build()));
        return household.toBuilder().taxes(taxes).build();
    }

    private Filed filed(
            FilingYear year,
            Map<PersonId, TaxpayerIncome> incomes,
            HouseholdClaims.SeparateReturns separate,
            YearReturns returns) {
        var first = Refiled.builder()
                .incomes(incomes)
                .filed(withWorkersBenefit(year, split.returns(year, incomes, separate, returns)))
                .build();
        if (addBacksInTaxBase(first.filed().household()).isEmpty()) {
            return first.filed();
        }
        var solved = FixedPoint.exactly(first, ADD_BACK_ROUNDS, last -> {
            var addBacks = addBacksInTaxBase(last.filed().household());
            if (addBacks.isEmpty()) {
                return FixedPoint.Round.of(last, Money.ZERO);
            }
            var before = last.before();
            if (before != null && centsCycle(addBacks, last.incomes(), before.incomes())) {
                // A cent's 2-cycle, the rounding of the lines between: the year is filed on the side with the lesser
                // B, the lesser credit and so the tax payable (as REFUND_KEPT's whole-dollar 2-cycle is settled).
                var lesser = Money.sum(carried(addBacks, before.incomes()))
                                .isLessThan(Money.sum(carried(addBacks, last.incomes())))
                        ? before
                        : last;
                return FixedPoint.Round.of(lesser.toBuilder().before(null).build(), Money.ZERO);
            }
            var again = new LinkedHashMap<>(last.incomes());
            Money changed = Money.ZERO;
            for (var e : addBacks.entrySet()) {
                var income = getRequired(again, e.getKey());
                var credits = income.credits();
                changed = changed.plus(
                        e.getValue().minus(credits.workersBenefitAddBack()).abs());
                again.put(e.getKey(), income.withCredits(credits.withWorkersBenefitAddBack(e.getValue())));
            }
            var refiled = Refiled.builder()
                    .incomes(again)
                    .filed(withWorkersBenefit(year, split.returns(year, again, separate, returns)))
                    .before(last.toBuilder().before(null).build())
                    .build();
            return FixedPoint.Round.of(refiled, changed);
        });
        var filed = solved.value().filed();
        if (solved.convergence().settled()) {
            return filed;
        }
        var taxes = new LinkedHashMap<PersonId, PersonalTax>();
        filed.household()
                .taxes()
                .forEach((id, tax) -> taxes.put(
                        id,
                        addBackInTaxBase(getRequired(filed.household().claimed(), id), tax)
                                ? tax.withWorkersBenefitAddBackSearch(solved.convergence())
                                : tax));
        return Filed.builder()
                .household(filed.household().toBuilder().taxes(taxes).build())
                .claimants(filed.claimants())
                .build();
    }

    /**
     * The rounds of s. 117(2.1)'s B: each files the year again with the B the last round's returns give (which feeds
     * both s. 126(7)'s foreign tax credit base and s. 127.5's Division E tax for minimum tax). B is the
     * lesser of the benefit deemed paid (s. 117(2.1)(a)) and the advances s. 117(2.1)(b) attributes, a couple's
     * together, known once the year's returns give the benefit; where the s. 20(12) deduction is chosen by the credit
     * it leaves (CREDIT_FIRST), a larger B covers more foreign tax, so less is deducted, net income and the benefit's
     * adjusted net income rise, and in the benefit's phase-out B can fall again. Each round moves B by a fraction of
     * the last move, well under one (the phase-out rate times the foreign share, grown by the deduction's own round),
     * so the rounds close on the B the year's returns give back, to the cent. Where the lines' rounding leaves the
     * rounds alternating between two B a cent apart, the year is filed with the lesser ({@link #centsCycle}); rounds
     * that run out are warned (WORKERS_BENEFIT_ADD_BACK_NOT_SETTLED), the year filed with the last round's.
     */
    private static final int ADD_BACK_ROUNDS = 10;

    /** A round's incomes, their returns, and the round before's ({@code before}, none for the first). */
    @Builder(toBuilder = true)
    private record Refiled(
            Map<PersonId, TaxpayerIncome> incomes,
            Filed filed,
            @Nullable Refiled before) {

        Refiled {
            incomes = Maps.copyOf(incomes);
        }
    }

    /**
     * Whether the B each return gives ({@code given}) is the one the round before carried, a cent from the one it
     * carries now: the rounds alternate between the two.
     */
    private static boolean centsCycle(
            Map<PersonId, Money> given, Map<PersonId, TaxpayerIncome> now, Map<PersonId, TaxpayerIncome> before) {
        return given.entrySet().stream().allMatch(e -> {
            Money carried = getRequired(now, e.getKey()).credits().workersBenefitAddBack();
            return e.getValue().equals(getRequired(before, e.getKey()).credits().workersBenefitAddBack())
                    && !e.getValue().minus(carried).abs().isGreaterThan(Money.CENT);
        });
    }

    /** The B each of {@code who} carries on {@code incomes}. */
    private static List<Money> carried(Map<PersonId, Money> who, Map<PersonId, TaxpayerIncome> incomes) {
        return who.keySet().stream()
                .map(id -> getRequired(incomes, id).credits().workersBenefitAddBack())
                .toList();
    }

    private Filed withWorkersBenefit(FilingYear year, Filed filed) {
        return Filed.builder()
                .household(withWorkersBenefit(
                        year.year(), filed.household(), year.couple(), year.dependants(), year.inflation()))
                .claimants(filed.claimants())
                .build();
    }

    /**
     * s. 117(2.1)'s B where a return's tax computation reads it: s. 120.4(3)'s floor in s. 126(7)'s foreign tax base,
     * and s. 127.5's minimum tax comparison for a living taxpayer with a positive minimum amount. Each such return
     * whose line 41500 as the year's returns give it isn't the one it carries.
     */
    private static Map<PersonId, Money> addBacksInTaxBase(Household household) {
        var claimed = household.claimed();
        var taxes = household.taxes();
        Map<PersonId, Money> addBacks = null;
        for (var e : claimed.entrySet()) {
            PersonId id = e.getKey();
            var income = e.getValue();
            var tax = getRequired(taxes, id);
            if (!addBackInTaxBase(income, tax)) {
                continue;
            }
            Money addBack = tax.advancedWorkersBenefitAddBack();
            if (!addBack.equals(income.credits().workersBenefitAddBack())) {
                if (addBacks == null) {
                    addBacks = new LinkedHashMap<>();
                }
                addBacks.put(id, addBack);
            }
        }
        return addBacks == null ? Map.of() : addBacks;
    }

    private static boolean addBackInTaxBase(TaxpayerIncome income, PersonalTax tax) {
        return income.paysForeignNonBusinessTax()
                || (!income.status().diesThisYear()
                        && tax.t691().minimumAmount().isPositive());
    }

    /**
     * The returns with the Canada workers benefit each deems paid (Schedule 6) and the advances of it each adds back on
     * line 41500 (s. 117(2.1)), which only that line moves; the choices compare the tax less every payment the returns
     * deem (docs/model/personal-tax.md, Conventions).
     */
    private Household withWorkersBenefit(
            Year year,
            Household household,
            boolean couple,
            List<ClaimedDependant> dependants,
            InflationIndex inflation) {
        var cwb = federalTables.forYear(year, inflation).getWorkersBenefit();
        var benefits = Schedule6.benefits(cwb, household.taxes(), household.claimed(), couple, dependants);
        if (benefits.isEmpty()) {
            return household;
        }
        var addBacks = Schedule6.addBacks(cwb, benefits, household.taxes(), household.claimed(), couple, dependants);
        var taxes = new LinkedHashMap<>(household.taxes());
        benefits.forEach((id, lines) -> taxes.computeIfPresent(
                id,
                (_, tax) -> tax.withWorkersBenefit(lines.totalBenefit())
                        .withSchedule6(lines)
                        .withAdvancedWorkersBenefit(addBacks.getOrDefault(id, Money.ZERO))));
        return household.toBuilder().taxes(taxes).build();
    }

    /**
     * The incomes the couple's pension split is chosen on: as the returns file them, each death's rights or things
     * where its election puts them.
     */
    Map<PersonId, TaxpayerIncome> splitIncomes(FilingYear year) {
        var given = fromSlips(year.incomes());
        if (!year.owingRightsOrThings().isEmpty()) {
            given = RightsOrThingsReturns.withRightsOrThingsPlaced(
                    given, RightsOrThingsReturns.separatelyElected(year, given));
        }
        return split.placed(year.year(), given, year.inflation());
    }

    /**
     * Form T1A's amounts L and R of a person's year: s. 111(8)'s non-capital loss, and the net capital loss; and what
     * the lines of each kind may total, never what the losses an estate transfers add to them (s. 164(6)(f)).
     */
    @Builder
    record YearsLosses(
            Money nonCapitalLoss, Money netCapitalLoss, Money nonCapitalLossLimit, Money netCapitalLossLimit) {

        YearsLosses {
            requireNonNull(nonCapitalLoss);
            requireNonNull(netCapitalLoss);
            requireNonNull(nonCapitalLossLimit);
            requireNonNull(netCapitalLossLimit);
        }

        static YearsLosses of(PersonalTax tax) {
            return YearsLosses.builder()
                    .nonCapitalLoss(tax.nonCapitalLossForYear())
                    .netCapitalLoss(tax.netCapitalLossForYear())
                    .nonCapitalLossLimit(tax.nonCapitalLossCarryBackLimit())
                    .netCapitalLossLimit(tax.netCapitalLossCarryBackLimit())
                    .build();
        }
    }

    /**
     * Each person's {@link YearsLosses} worked from income alone, for a year no filing reaches (the year's facts,
     * which a refused claim doesn't move): Division B's net income and Division C's deductions (T1NetIncome,
     * T1TaxableIncome), on the incomes as {@link #splitIncomes} places them, with the T1032 splits, the s. 20(12)
     * deductions and the s. 63 child care deductions the year gives (child care's income comparison, s. 63(2), worked
     * the same way without it), an election it leaves out not made: no credit is worked.
     */
    Map<PersonId, YearsLosses> yearsLosses(FilingYear year) {
        var incomes = year.incomes();
        var childCare = year.childCare();
        if (childCare != null && childCare.hasPayments()) {
            var withoutIt = new LinkedHashMap<PersonId, Money>();
            incomeSide(year.withChildCare(null))
                    .forEach((id, worked) -> withoutIt.put(
                            id, worked.net().netIncome().plus(worked.net().oasRecovery())));
            incomes = withChildCare(year.year(), incomes, childCare, year.dependants(), withoutIt, year.inflation())
                    .incomes();
        }
        var federal = federalTables.forYear(year.year(), year.inflation());
        var losses = new LinkedHashMap<PersonId, YearsLosses>();
        incomeSide(year.withIncomes(incomes).withChildCare(null)).forEach((id, worked) -> {
            // The year's own net capital loss claimed, left out, is chosen with the T1A, never taking from lines given:
            // amount R is then the whole loss.
            var raw = worked.income();
            var elections = raw.elections();
            var income = elections.netCapitalLossForYear().isGiven()
                    ? raw
                    : raw.withElections(elections.withNetCapitalLossForYear(Claim.of(Money.ZERO)));
            var taxable = T1TaxableIncome.of(year.year(), federal, income, worked.net());
            losses.put(
                    id,
                    YearsLosses.builder()
                            .nonCapitalLoss(taxable.nonCapitalLossForYear())
                            .netCapitalLoss(taxable.netCapitalLossForYear())
                            .nonCapitalLossLimit(taxable.nonCapitalLossCarryBackLimit())
                            .netCapitalLossLimit(taxable.netCapitalLossCarryBackLimit())
                            .build());
        });
        return losses;
    }

    /**
     * Each one's capital gains and losses of the year, from income alone: the taxable capital gains (T1 line 12700, the
     * s. 3(b) amount) and the year's own net capital loss at its rate (Schedule 3 line 19900) before any of it is
     * claimed.
     */
    Map<PersonId, YearsCapital> yearsCapital(FilingYear year) {
        var capital = new LinkedHashMap<PersonId, YearsCapital>();
        incomeSide(year.withChildCare(null))
                .forEach((id, worked) -> capital.put(
                        id,
                        YearsCapital.builder()
                                .taxableGains(worked.net().taxableGains())
                                .netCapitalLoss(worked.net().yearsNetCapitalLoss())
                                .build()));
        return capital;
    }

    /** A year's taxable capital gains and its own net capital loss, each at the year's rate. */
    @Builder
    record YearsCapital(Money taxableGains, Money netCapitalLoss) {

        YearsCapital {
            requireNonNull(taxableGains);
            requireNonNull(netCapitalLoss);
        }
    }

    /**
     * Each return's line 9 limit on its gifts (Schedule 9), from income alone: a final return's where a separate
     * return of rights or things is elected, its rights or things off it.
     */
    Map<PersonId, Money> giftsLimits(FilingYear year) {
        var federal = federalTables.forYear(year.year(), year.inflation());
        var limits = new LinkedHashMap<PersonId, Money>();
        incomeSide(year.withChildCare(null))
                .forEach((id, worked) -> limits.put(
                        id,
                        Schedule9.limit(federal, worked.income(), worked.net().netIncome())));
        return limits;
    }

    @Builder
    private record IncomeSide(TaxpayerIncome income, T1NetIncome net) {}

    /** Each one's income and Division B net income as {@link #yearsLosses} works them. */
    private Map<PersonId, IncomeSide> incomeSide(FilingYear year) {
        var placed = splitIncomes(year);
        var incomes = year.couple() && placed.size() == 2
                ? split.applySplits(
                        year.year(),
                        placed,
                        split.electedSplits(year.year(), placed, year.inflation()),
                        year.inflation())
                : placed;
        var federal = federalTables.forYear(year.year(), year.inflation());
        var worked = new LinkedHashMap<PersonId, IncomeSide>();
        incomes.forEach((id, given) -> {
            // A claim of losses left out is the most the year can use: never past the income, so no loss of its own.
            var income = given.rules() == null
                    ? given.toBuilder().rules(ReturnRules.DEFAULT).build()
                    : given;
            worked.put(
                    id,
                    IncomeSide.builder()
                            .income(income)
                            .net(T1NetIncome.of(
                                    year.year(),
                                    federal,
                                    income,
                                    Money.ZERO,
                                    income.findForeignTaxDeductionClaimed().orElse(Money.ZERO)))
                            .build());
        });
        return worked;
    }

    /** Each one's split-pension amount as pensioner (T1032 line 22), and how the search for them ended. */
    @Builder(toBuilder = true)
    record PensionSplit(Map<PersonId, Money> amounts, Convergence search) {

        PensionSplit {
            amounts = Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
            requireNonNull(search);
        }
    }

    /**
     * The year filed as if no separate return were (s. 118.93), from the claims the year gives ({@link
     * RightsOrThingsReturns#unclaimed}).
     */
    RightsOrThingsReturns.Unclaimed unclaimed(FilingYear year) {
        return unclaimed(year, returns(year.year(), year.inflation()));
    }

    RightsOrThingsReturns.Unclaimed unclaimed(FilingYear year, YearReturns returns) {
        return rightsOrThings.unclaimed(year, returns);
    }

    /** The final returns' claim options under s. 118.93 ({@link RightsOrThingsReturns#finalReturnClaimOptions}). */
    List<FilingYear> finalReturnClaimOptions(FilingYear year, RightsOrThingsReturns.Unclaimed unclaimed) {
        return rightsOrThings.finalReturnClaimOptions(year, unclaimed);
    }

    /** Every return's tax, the separate returns' with them. */
    static Money householdTax(Household household) {
        return Money.sum(household.taxes().values().stream()
                .map(PersonalTax::everyReturnsTax)
                .toList());
    }

    static Map<PersonId, TaxpayerIncome> fromSlips(Map<PersonId, TaxpayerIncome> incomes) {
        var written = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((id, income) -> written.put(id, income.dividendsFromSlips()));
        return written;
    }

    @Override
    public Map<PersonId, Money> maximumSplitPensionAmounts(
            Year year, Map<PersonId, TaxpayerIncome> incomes, InflationIndex inflation) {
        return split.maximumSplitPensionAmounts(year, fromSlips(incomes), inflation);
    }

    @Override
    public boolean choosesElections() {
        return false;
    }

    @Override
    public Map<PersonId, PersonalTax> withMarginalRates(Year year, Household household, InflationIndex inflation) {
        var returns = returns(year, inflation);
        var taxes = new LinkedHashMap<PersonId, PersonalTax>();
        household
                .taxes()
                .forEach((id, tax) -> taxes.put(
                        id,
                        tax.withMarginalRate(
                                returns.marginalRate(choosing.apart(getRequired(household.claimed(), id), tax), tax))));
        return taxes;
    }

    @Override
    public CarriedForward carriedForward(Year year, CarryForwardInputs inputs, Household household) {
        return carryForwards.carriedForward(year, inputs, household);
    }

    @Override
    public CarriedForward carriedIn(
            Year year,
            Map<Year, Money> donations,
            Map<PersonId, Map<Year, Money>> ownDonations,
            Map<PersonId, Map<Year, Money>> minimumTax) {
        return carryForwards.carriedIn(year, donations, ownDonations, minimumTax);
    }
}
