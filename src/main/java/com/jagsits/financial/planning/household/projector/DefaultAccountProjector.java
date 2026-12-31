package com.jagsits.financial.planning.household.projector;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.attribution.CorporateAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.registered.FhsaCalculator;
import com.jagsits.financial.personal.registered.FhsaRules;
import com.jagsits.financial.personal.registered.LumpSumWithholding;
import com.jagsits.financial.personal.registered.RespCalculator;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.registered.RrspCalculator;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.TfsaCalculator;
import com.jagsits.financial.personal.registered.TfsaLimits;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxPayments;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.DayStage;
import com.jagsits.financial.planning.flow.MoneyFlow;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Grows every account at (1+r)^(days / days in year) between dates.
 * <ul>
 *   <li>A payment is taken from its source (default: the cash-flow account). If the source runs short, the cash-flow
 *       account covers what it can, then the funding policy draws from other accounts; anything left is a shortfall.
 *       Balances never go negative, and a transfer moves only what was funded. External payments (pay) come from
 *       outside the plan into their target.</li>
 *   <li>Accounts aren't drawn before their earliest withdrawal date; for a spousal RRSP it defaults to January 1 of the
 *       first year withdrawals are no longer attributed to the contributor. Group RRSPs can't be drawn before the
 *       owner's retirement date.</li>
 *   <li>Tax is paid on December 31 from the cash-flow account. Paying it can create more taxable income (e.g. an RRSP
 *       withdrawal), so it's recalculated until it stops changing.</li>
 * </ul>
 */
class DefaultAccountProjector implements AccountProjector {

    private final TfsaLimits tfsaLimits;
    private final CorporateAttributionCalculator attributionCalculator;
    private final SpousalAttributionCalculator spousalAttributionCalculator;
    private final TfsaCalculator tfsaCalculator;
    private final FhsaCalculator fhsaCalculator;
    private final FhsaRules fhsaRules;
    private final RespCalculator respCalculator;
    private final RespRules respRules;
    private final RrspRules rrspRules;
    private final RrspCalculator rrspCalculator;
    private final LumpSumWithholding lumpSumWithholding;
    private final TaxPaymentSchedule taxSchedule;
    private final PersonalTaxRules taxRules;
    private final OasRules oasRules;
    private final List<BenefitSchedule> benefits;
    private final GisSchedule gisSchedule;
    private final WorkersBenefitAdvanceSchedule workersBenefitAdvances;
    /**
     * January 1: locked-in money unlocked, then each RRIF's and LIF's limits for the year.
     */
    private final List<YearStep> opening;
    /**
     * December 31, before the TFSA tax, deaths and tax: planned gains realized, then RRIF and LIF minimums topped up.
     */
    private final List<YearStep> closing;

    private final DeathRollovers deathRollovers = new DeathRollovers();
    private final AccountsAtDeath accountsAtDeath = new AccountsAtDeath();
    private final TaxSettlement taxSettlement;
    private final IncomeFills incomeFills = new IncomeFills();

    DefaultAccountProjector(
            TfsaLimits tfsaLimits,
            TfsaCalculator tfsaCalculator,
            FhsaCalculator fhsaCalculator,
            FhsaRules fhsaRules,
            RespCalculator respCalculator,
            RespRules respRules,
            WithdrawalLimitsCalculator withdrawalLimits,
            RrspRules rrspRules,
            RrspCalculator rrspCalculator,
            LumpSumWithholding lumpSumWithholding,
            TaxPayments taxPayments,
            PersonalTaxEngine personalTaxEngine,
            PersonalTaxRules taxRules,
            GisCalculator gisCalculator,
            OasRules oasRules,
            ChildBenefitCalculator childBenefitCalculator,
            SalesTaxCreditCalculator salesTaxCreditCalculator,
            ByProvince<ProvincialResidenceMapping> residenceMappings,
            ByProvince<ProvincialGisSupplement> gisSupplements,
            BenefitPaymentDates paymentDates,
            CorporateAttributionCalculator attributionCalculator,
            SpousalAttributionCalculator spousalAttributionCalculator) {
        this.attributionCalculator = attributionCalculator;
        this.spousalAttributionCalculator = spousalAttributionCalculator;
        this.tfsaLimits = tfsaLimits;
        this.tfsaCalculator = tfsaCalculator;
        this.fhsaCalculator = fhsaCalculator;
        this.fhsaRules = fhsaRules;
        this.respCalculator = respCalculator;
        this.respRules = respRules;
        this.rrspRules = rrspRules;
        this.rrspCalculator = rrspCalculator;
        this.lumpSumWithholding = lumpSumWithholding;
        this.taxSchedule = new TaxPaymentSchedule(personalTaxEngine, taxPayments);
        this.taxRules = taxRules;
        this.oasRules = oasRules;
        this.gisSchedule = new GisSchedule(gisCalculator, oasRules, paymentDates, gisSupplements);
        this.workersBenefitAdvances = new WorkersBenefitAdvanceSchedule(paymentDates);
        this.benefits = List.of(
                gisSchedule,
                new ChildBenefitSchedule(childBenefitCalculator, paymentDates),
                new SalesTaxCreditSchedule(salesTaxCreditCalculator, residenceMappings, paymentDates));
        var retirementWithdrawals = new RetirementWithdrawals(withdrawalLimits);
        var unlocking = new LockedInUnlocking(withdrawalLimits);
        // A small balance unlocks after the year's limits: a LIF's minimum is paid out of it first.
        this.opening = List.of(unlocking, retirementWithdrawals::openYear, unlocking::unlockSmallBalances);
        this.closing = List.of(
                (_, books, date) -> books.settleSpousalLoans(date),
                new PortfolioYearEnd(),
                (_, books, date) -> retirementWithdrawals.yearEnd(books, date),
                unlocking::unlockAtConversion,
                new FhsaMaturity(),
                new RespYearStep());
        this.taxSettlement = new TaxSettlement(taxSchedule);
    }

    @Override
    public AccountSimulation start(AccountPlan plan) {
        return new Simulation(plan);
    }

    private final class Simulation implements AccountSimulation {
        private final AccountPlan plan;
        private final Map<Year, List<HouseholdFlow.Scheduled>> byYear;

        private final HouseholdState state;
        /**
         * December 31, in the law's order: the closing steps, the TFSA excess tax, the deaths (their final returns are
         * the year's tax), the tax (the RRSP excess tax in it, before the balance is settled), the probate a final
         * return's refund adds, the ledgers closed, the year reported, and only then the deceased's accounts passed to
         * their heirs.
         */
        private final List<YearStep> yearEnd;

        private Year nextYear;
        /** The last year's books, for a rework at its end (CorporateRun.endYear) of the year before it. */
        private @Nullable HouseholdBooks lastBooks;
        /**
         * The year before the last's dividends and the income they add, kept only where a corporation's taxation year
         * ends on a day other than December 31 (AccountPlan.retypesReachTheYearBefore): its close in the last year can
         * retype a capital dividend of the year before (retypeCapital).
         */
        private @Nullable EarlierBooks earlierBooks;
        /**
         * Open-year draws carried across a snapshot restore for plans with non-December-31 corporate year ends,
         * consumed by the first {@link #step} after restore.
         */
        private @Nullable EarlierDraws restoredDraws;

        private final StatementsFiled statementsFiled = new StatementsFiled();

        Simulation(AccountPlan plan) {
            this.plan = plan;
            var byYear = new HashMap<Year, List<HouseholdFlow.Scheduled>>();
            plan.flows()
                    .forEach(flow -> byYear.computeIfAbsent(Year.from(flow.date()), _ -> new ArrayList<>())
                            .add(flow));
            byYear.replaceAll((_, flows) -> onTheDay(flows));
            this.byYear = byYear;
            var state = new HouseholdState(
                    plan,
                    tfsaCalculator,
                    fhsaCalculator,
                    fhsaRules,
                    respCalculator,
                    respRules,
                    rrspRules,
                    rrspCalculator,
                    taxSchedule,
                    taxRules,
                    spousalAttributionCalculator);
            this.state = state;
            var deaths = new DeathsAtYearEnd(
                    plan.probate(),
                    plan.deathDispositions(),
                    plan.realEstateAtDeath(),
                    accountsAtDeath,
                    deathRollovers);
            var steps = new ArrayList<>(closing);
            steps.addAll(List.of(
                    (context, books, date) -> state.debts.yearEnd(context.year(), date, (HouseholdBooks) books),
                    (_, books, date) -> books.room().settleTfsaExcessTax(books, date),
                    deaths,
                    new TaxAtYearEnd(
                            plan.tax(),
                            state.rrsp,
                            incomeFills,
                            taxSettlement,
                            oasRules,
                            plan.employmentEnds(),
                            plan.businessEnds(),
                            plan.businessNetIncome()),
                    // What the province owes or recovers on its top-up paid on a year not yet run, now the year's
                    // income is known: an estate's in its probate.
                    (context, books, _) -> {
                        if (state.gisAdjustments.due(context.year())) {
                            Year next = context.year().plusYears(1);
                            books.report()
                                    .supplementsOwed(
                                            gisSchedule.determine(inputs(context, books, next, next.atDay(1))));
                        }
                    },
                    deaths.probateOnRefund(),
                    (context, books, _) -> books.ledgers().forEach(l -> l.endYear(context.year())),
                    (_, books, _) -> {
                        var allReturnAmounts =
                                new LinkedHashMap<>(books.report().getTax().taxableIncome());
                        allReturnAmounts.putAll(books.income().dependantAccountIncome());
                        books.report()
                                .close(
                                        books,
                                        state.takeReassessed(),
                                        state.takeOverpayments(),
                                        books.room().close(allReturnAmounts));
                    },
                    deaths.passOn()));
            this.yearEnd = List.copyOf(steps);
            this.nextYear = plan.timeline().getStartYear();
        }

        @Override
        public @Nullable Snapshot snapshot() {
            EarlierDraws priorDraws = null;
            if (plan.retypesReachTheYearBefore()) {
                priorDraws = lastBooks != null ? lastBooks.drawnOnOpenYears() : restoredDraws;
                if (priorDraws != null
                        && priorDraws.dividends().values().stream()
                                .anyMatch(o -> o.use()
                                        .used(com.jagsits.financial.common.DividendType.CAPITAL)
                                        .isPositive())) {
                    return null;
                }
            }
            return new SimulationSnapshot(nextYear, state.snapshot(), statementsFiled.snapshot(), priorDraws);
        }

        @Override
        public void restore(Snapshot snapshot) {
            var saved = (SimulationSnapshot) snapshot;
            nextYear = saved.nextYear;
            state.restore(saved.state);
            statementsFiled.restore(saved.statementsFiled);
            lastBooks = null;
            earlierBooks = null;
            restoredDraws = saved.priorDraws;
        }

        @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
        private static final class SimulationSnapshot implements AccountSimulation.Snapshot {
            private final Year nextYear;
            private final HouseholdState.Snapshot state;
            private final StatementsFiled.Snapshot statementsFiled;
            private final @Nullable EarlierDraws priorDraws;
        }

        @Override
        public YearEndRework reworkSuperficialLosses(Year year) {
            var books = lastBooks;
            Year knownBy = nextYear.minusYears(1);
            var more = SuperficialRework.rework(
                    state,
                    year,
                    knownBy,
                    books == null
                            ? SuperficialRework.Redetermination.NONE
                            : (baseYear, before) -> redetermined(books, baseYear, before),
                    books == null ? null : books.income().filed().byPerson());
            return settled(year, knownBy, more);
        }

        @Override
        public YearEndRework retypeCapital(Year year, Map<CorporationId, List<Retyped>> retyped) {
            var books = lastBooks;
            Year knownBy = nextYear.minusYears(1);
            if (retyped.isEmpty()) {
                return YearEndRework.NONE;
            }
            if (books == null) {
                throw new IllegalStateException(year + "'s dividends retyped before a year has run");
            }
            // The year just run's returns as settled, which a rework of the year before reads as well (its benefits
            // and advances on it), before any retype of the year's own.
            var settledReturns = books.income().filed().byPerson();
            if (year.equals(knownBy)) {
                return reworked(
                        year,
                        books,
                        EarlierBooks.of(books),
                        settledReturns,
                        retyped.keySet(),
                        () -> retyped.forEach(books.dividends::retype));
            }
            var earlier = earlierBooks;
            if (earlier == null || !year.equals(knownBy.minusYears(1))) {
                throw new IllegalStateException(year + "'s dividends retyped once " + knownBy + " has run");
            }
            var resettled = new LinkedHashSet<CorporationId>();
            var yearBefore = reworked(
                    year,
                    books,
                    earlier,
                    settledReturns,
                    retyped.keySet(),
                    () -> retyped.forEach((corporationId, parts) -> {
                        if (earlier.dividends().retype(corporationId, parts)) {
                            resettled.add(corporationId);
                        }
                    }));
            var rework = yearBefore.toBuilder()
                    .corporateDividends(Map.of())
                    .corporateDividendsYearBefore(yearBefore.corporateDividends())
                    .build();
            if (resettled.isEmpty()) {
                return rework;
            }
            // The year before's freeze redemptions settled again, the year's own are from the state they now leave
            // (s. 112(3)(a)): what that moves of its gains or losses on the shares redeemed reassessed in it.
            return rework.plus(reworked(
                    knownBy,
                    books,
                    EarlierBooks.of(books),
                    settledReturns,
                    resettled,
                    () -> resettled.forEach(books.dividends::resettleAfterTheYearBefore)));
        }

        /**
         * {@code year}'s books ({@code target}) changed ({@code changing}: a retype, or its freeze payments settled
         * again), its returns reassessed at the year just run's end with what that moves of each person's, the benefits
         * on them redetermined from the year just run's books ({@code books}); the changed corporations' dividends as
         * they now stand in {@link YearEndRework#corporateDividends}.
         */
        private YearEndRework reworked(
                Year year,
                HouseholdBooks books,
                EarlierBooks target,
                Map<PersonId, ReturnAmounts> settledReturns,
                Set<CorporationId> corporations,
                Runnable changing) {
            Year knownBy = nextYear.minusYears(1);
            var income = target.income();
            var dividends = target.dividends();
            var dependantIncome = target.dependantIncome();
            var before = income.corporateIncome();
            var beforeDependants = dependantIncome.get();
            changing.run();
            income.dividendsRetyped();
            var after = income.corporateIncome();
            var afterDependants = dependantIncome.get();
            var changes = new LinkedHashMap<PersonId, ReturnAmounts>();
            after.forEach((person, now) -> {
                var change = now.retypedFrom(before.getOrDefault(person, ReturnAmounts.NONE));
                if (!change.equals(ReturnAmounts.NONE)) {
                    changes.put(person, change);
                }
            });
            var more = SuperficialRework.reassessed(
                    state,
                    year,
                    knownBy,
                    (baseYear, was) -> redetermined(books, baseYear, was),
                    settledReturns,
                    changes);
            if (!afterDependants.equals(beforeDependants)) {
                var depMore = state.plan.tax().reworkDependantIncome(year, afterDependants);
                more = mergeDependantReassessment(more, depMore);
            }
            var splits = new LinkedHashMap<CorporationId, DividendSplit>();
            plan.corporations().stream()
                    .filter(source -> corporations.contains(source.corporationId()))
                    .forEach(source -> splits.putIfAbsent(source.corporationId(), dividends.split(source)));
            return settled(year, knownBy, more).toBuilder()
                    .corporateDividends(splits)
                    .build();
        }

        private static Reassessment mergeDependantReassessment(Reassessment base, Reassessment dep) {
            if (dep.equals(Reassessment.NONE)) {
                return base;
            }
            var tax = new LinkedHashMap<>(base.tax());
            dep.tax().forEach((id, amount) -> tax.merge(id, amount, Money::plus));
            var deemed = new LinkedHashMap<>(base.paymentsDeemed());
            dep.paymentsDeemed().forEach((id, amount) -> deemed.merge(id, amount, Money::plus));
            return base.toBuilder().tax(tax).paymentsDeemed(deemed).build();
        }

        /**
         * A rework's reassessment paid with each person's next balance; in the plan's last year, by the estate, as the
         * benefits it takes back are.
         */
        private YearEndRework settled(Year year, Year knownBy, Reassessment more) {
            var rework = YearEndRework.builder()
                    .januaryAdvance(more.januaryAdvance())
                    .totalPayable(more.totalPayable())
                    .workersBenefitAdvances(more.workersBenefitAdvances())
                    .estatesLeft(Map.of())
                    .corporateDividends(Map.of())
                    .corporateDividendsYearBefore(Map.of());
            if (knownBy.equals(plan.timeline().getLastYear())) {
                // In the last year the balance settled netted the next January's advance; how that advance moved is
                // owed to (or by) the estate, as how line 41500 (ITA s. 117(2.1)) moved is in the tax.
                Money benefitsTaken = Money.sum(more.benefits().values().stream()
                                .map(BenefitOverpayments::total)
                                .toList())
                        .minus(Money.sum(more.januaryAdvance().values()));
                if (year.isBefore(knownBy)) {
                    benefitsTaken =
                            benefitsTaken.plus(Money.sum(more.paymentsDeemed().values()));
                }
                // The OAS Act's excess still to be recovered is a debt due (s. 37(2)), the estate's, no payment being
                // left to set it off against; less what is owed to them.
                benefitsTaken = benefitsTaken.plus(Money.sum(
                        List.copyOf(state.gisAdjustments.takeFederalDebts().values())));
                return rework.estate(AfterPlan.builder()
                                .tax(more.totalTax())
                                .benefits(benefitsTaken)
                                .overpayments(more.benefits())
                                .build())
                        .build();
            }
            var estatesLeft = SuperficialRework.payWithBalance(state, more, knownBy);
            state.reassessed(more.totalTax());
            state.overpaid(more.benefits());
            return rework.estate(AfterPlan.NONE).estatesLeft(estatesLeft).build();
        }

        @Override
        public List<DividendReceived> receivedIn(CorporationId corporationId, TaxYear taxYear) {
            var books = lastBooks;
            if (books == null) {
                throw new IllegalStateException("No year has started");
            }
            return books.dividends.receivedIn(corporationId, taxYear);
        }

        @Override
        public Drawn drawnSoFar() {
            var books = lastBooks;
            if (books == null) {
                throw new IllegalStateException("No year has started");
            }
            var dividends = new LinkedHashMap<CorporationId, DividendSplit>();
            plan.corporations()
                    .forEach(source -> dividends.putIfAbsent(source.corporationId(), books.dividends.split(source)));
            return Drawn.builder()
                    .dividends(dividends)
                    .dividendsByDate(books.booked().dividendsByDate())
                    .loanRepayments(books.booked().loanRepayments())
                    .capitalReturned(books.booked().capitalReturned())
                    .loansNotRepaid(books.funding.loansNotRepaid())
                    .build();
        }

        @Override
        public AccountsYear step(
                Year year, List<HouseholdFlow.Scheduled> decided, List<AccountPlan.CorporateAttribution> attributions) {
            if (!year.equals(nextYear)) {
                throw new IllegalStateException(
                        "Expected " + nextYear + ", not " + year + ": years must come in order");
            }
            nextYear = nextYear.plusYears(1);
            var flows = merged(
                    byYear.getOrDefault(year, List.of()),
                    decided.stream().sorted(MoneyFlow.ON_THE_DAY).toList());
            var last = lastBooks;
            EarlierDraws earlierDraws = EarlierDraws.NONE;
            if (plan.retypesReachTheYearBefore()) {
                if (last != null) {
                    earlierDraws = last.drawnOnOpenYears();
                } else if (restoredDraws != null) {
                    earlierDraws = restoredDraws;
                }
            }
            restoredDraws = null;
            // A taxation year open past the last year's end (one ending on another day than December 31) goes on from
            // what that year drew on it: its pools, its tiers and its cash.
            var books = new HouseholdBooks(
                    year,
                    state,
                    plan.drawdown(),
                    YearIncome.of(withPaidBeforeStart(plan.earnings().paidBeforeStart(year), flows)),
                    rrspRules,
                    lumpSumWithholding,
                    tfsaLimits,
                    attributions,
                    attributionCalculator,
                    spousalAttributionCalculator,
                    this::redetermined,
                    earlierDraws);
            earlierBooks = plan.retypesReachTheYearBefore() && last != null ? EarlierBooks.of(last) : null;
            lastBooks = books;
            return project(books, flows);
        }

        /**
         * The benefits the year after {@code baseYear} paid on it, on each person's return as assessed {@code before}
         * a rework and as it now is: what each owes for them.
         */
        private Map<PersonId, BenefitOverpayments> redetermined(
                HouseholdBooks books, Year baseYear, Map<PersonId, AssessedIncome> before) {
            Year year = baseYear.plusYears(1);
            LocalDate start = year.atDay(1);
            LocalDate from =
                    plan.timeline().startDate().isAfter(start) ? plan.timeline().startDate() : start;
            var asAssessed = inputs(books.context, books, year, from, year);
            var asPaid = asAssessed.toBuilder()
                    .baseYearIncomes(asAssessed.baseYearIncomes().asPaidOn(baseYear, before))
                    .build();
            var owed = new LinkedHashMap<PersonId, BenefitOverpayments>();
            benefits.forEach(schedule -> schedule.overpaid(asPaid, asAssessed)
                    .forEach((id, overpaid) -> owed.merge(id, overpaid, BenefitOverpayments::plus)));
            return owed;
        }

        /**
         * Of a year's books once the next has started, what a retype of its dividends reads: its dividends and the
         * income they add (the rest of its books let go).
         */
        @Builder(toBuilder = true)
        private record EarlierBooks(
                HouseholdIncome income,
                DividendLedger dividends,
                Supplier<Map<PersonId, DependantBookedIncome>> dependantIncome) {

            static EarlierBooks of(HouseholdBooks books) {
                return EarlierBooks.builder()
                        .income(books.income())
                        .dividends(books.dividends)
                        .dependantIncome(books::dependantBookedIncome)
                        .build();
            }
        }

        /**
         * Applies monthly OAS recovery tax withholding (ITA s. 180.2(3)–(4)) to OAS pension flows using the base
         * taxation year's adjusted income known by the end of the preceding year; each payment is booked net while
         * preserving gross OAS income (line 11300) and crediting the withheld tax to line 43700.
         */
        private HouseholdFlow.Income withOasRecoveryWithholding(
                HouseholdFlow.Income income, BaseYearIncomes.AsKnown known) {
            if (income.character() != TaxCharacter.OAS) {
                return income;
            }
            Year baseYear = BenefitYear.of(YearMonth.from(income.date())).baseYear();
            var baseIncome = known.calendarYear(income.personId(), baseYear);
            if (baseIncome.isEmpty() || !baseIncome.get().adjustedIncome().isPositive()) {
                return income;
            }
            Money withheld = taxRules.oasRecoveryWithholding(
                    baseYear, plan.market().indexation(), baseIncome.get().adjustedIncome(), income.gross());
            if (!withheld.isPositive()) {
                return income;
            }
            return income.toBuilder()
                    .amount(income.gross().minus(withheld))
                    .withheld(income.withheld().plus(withheld))
                    .tables(income.tables().plus(taxRules.tablesUsed(baseYear)))
                    .build();
        }

        private List<HouseholdFlow.Income> withOasWithholdingOnIncomes(
                List<HouseholdFlow.Income> flows, HouseholdBooks books, Year year) {
            if (flows.isEmpty()) {
                return flows;
            }
            var known = books.baseYearIncomes().asKnownBy(year.minusYears(1));
            var updated = new ArrayList<HouseholdFlow.Income>(flows.size());
            for (var flow : flows) {
                updated.add(withOasRecoveryWithholding(flow, known));
            }
            return updated;
        }

        private List<HouseholdFlow.Scheduled> withOasWithholdingOnScheduled(
                List<HouseholdFlow.Scheduled> flows, HouseholdBooks books, Year year) {
            if (flows.isEmpty()) {
                return flows;
            }
            var known = books.baseYearIncomes().asKnownBy(year.minusYears(1));
            var updated = new ArrayList<HouseholdFlow.Scheduled>(flows.size());
            for (var flow : flows) {
                updated.add(flow instanceof HouseholdFlow.Income i ? withOasRecoveryWithholding(i, known) : flow);
            }
            return updated;
        }

        private AccountsYear project(HouseholdBooks books, List<HouseholdFlow.Scheduled> payments) {
            var context = books.context;
            Year year = context.year();
            LocalDate yearStart = year.atDay(1);
            var paidBeforeStart = withOasWithholdingOnIncomes(plan.earnings().paidBeforeStart(year), books, year);
            payments = withOasWithholdingOnScheduled(payments, books, year);
            books.booked.paidBeforeStart(paidBeforeStart);
            if (plan.timeline().startDate().isAfter(yearStart)
                    && Year.from(plan.timeline().startDate()).equals(year)) {
                for (var ledger : books.ledgers()) {
                    ledger.slipsBeforeStart(yearStart, plan.timeline().startDate(), context.market())
                            .ifPresent(slips -> books.booked.slipsBeforeStart(
                                    ledger.account().getId(), slips));
                }
            }
            opening.forEach(step -> step.run(context, books, yearStart));
            var timeline = plan.timeline();
            var people = timeline.people();
            var personIds = new ArrayList<PersonId>(people.size());
            for (var person : people) {
                personIds.add(person.getId());
            }
            EstimatedIncomes.scheduled(personIds, withPaidBeforeStart(paidBeforeStart, payments))
                    .forEach((id, income) -> books.person(id).recordScheduledIncome(year, income));

            LocalDate cursor = timeline.startDate().isAfter(yearStart) ? timeline.startDate() : yearStart;
            // A taxable benefit moves no money: it's booked, in date order, without growing the accounts to its date or
            // coming between the same day's bills.
            var moves = new ArrayList<HouseholdFlow.Scheduled>(payments.size());
            var benefitFlows = new ArrayList<HouseholdFlow.Scheduled>();
            for (var payment : payments) {
                if (payment.movesMoney()) {
                    moves.add(payment);
                } else {
                    benefitFlows.add(payment);
                }
            }
            if (benefitFlows.size() > 1) {
                benefitFlows.sort(comparing(HouseholdFlow::date));
            }
            var benefits = new ArrayDeque<>(benefitFlows);
            for (var person : people) {
                books.booked.paidBeforeStart(
                        person.getId(),
                        taxSchedule.paidBefore(
                                year, cursor, books.person(person.getId()).instalments()));
            }
            var days = byDay(sameDayTogether(merged(moves, added(books, cursor))));
            var dates = new ArrayList<LocalDate>(days.size());
            for (var day : days) {
                dates.add(day.getFirst().getFirst().date());
            }
            var separations = new Separations(books, plan.tax(), plan.events(), benefits, cursor);
            for (int i = 0; i < days.size(); i++) {
                var day = days.get(i);
                var payment = day.getFirst().getFirst();
                cursor = separations.before(cursor, payment.date());
                while (!benefits.isEmpty() && !benefits.peek().date().isAfter(payment.date())) {
                    books.booked.book(benefits.removeFirst());
                }
                books.grow(cursor, payment.date());
                cursor = payment.date();
                plan.funding().dayStarted(cursor);
                books.addSuperficialCosts(cursor);
                books.drawAhead(days.subList(i, plan.drawdown().topUp().aheadUntil(dates, i)));
                books.apply(day);
            }
            cursor = separations.before(cursor, yearStart.plusYears(1));
            benefits.forEach(books.booked::book);
            books.grow(cursor, yearStart.plusYears(1));

            LocalDate december31 = year.atMonth(12).atDay(31);
            plan.funding().dayStarted(december31);
            books.addSuperficialCosts(december31);
            yearEnd.forEach(step -> step.run(context, books, december31));
            return books.report.getYear();
        }

        /** What a benefit schedule reads of the year and the household, from {@code from}. */
        private BenefitSchedule.Inputs inputs(
                YearStep.YearContext context, YearBooks books, Year year, LocalDate from) {
            return inputs(context, books, year, from, year.minusYears(1));
        }

        /** @param knownBy the year at whose end the base years' returns are as assessed */
        private BenefitSchedule.Inputs inputs(
                YearStep.YearContext context, YearBooks books, Year year, LocalDate from, Year knownBy) {
            var incomes = books.baseYearIncomes().asKnownBy(knownBy);
            return BenefitSchedule.Inputs.builder()
                    .year(year)
                    .from(from)
                    .people(plan.timeline().people())
                    .dependants(plan.dependants())
                    .events(plan.events())
                    .plannedIncome(context.plannedIncome())
                    .baseYearIncomes(incomes)
                    .estimatedIncomes(new EstimatedIncomes(
                            plan.employmentEnds(),
                            plan.businessEnds(),
                            plan.businessNetIncome(),
                            plan.tax()::selfEmployedCppPayable,
                            (id, y) -> books.person(id).findScheduledIncome(y),
                            incomes::gisBaseCalendarYear,
                            (id, y) -> books.person(id).findWithoutPension(y),
                            (id, y, pay) -> books.baseYearIncomes()
                                    .findReturns(y)
                                    .map(returns -> TaxAtYearEnd.withPay(plan.tax(), y, returns, id, pay))))
                    .gisAdjustments(state.gisAdjustments)
                    .statementsFiled(statementsFiled)
                    .residenceCosts(baseYear -> Optional.ofNullable(state.residenceCosts.get(baseYear)))
                    .inflation(plan.market().indexation())
                    .booked(books.booked())
                    .cashFlowAccountId(state.cashFlowAccount.account().getId())
                    .oasPensions(plan.oasPensions())
                    .build();
        }

        private List<HouseholdFlow.Scheduled> added(HouseholdBooks books, LocalDate from) {
            var added = new ArrayList<>(taxSchedule.payments(
                    books.year, from, plan.timeline().people(), plan.dependants(), plan.events(), books::person));
            if (added.stream()
                    .anyMatch(f -> f instanceof HouseholdFlow.TfsaExcessTax
                            || f instanceof HouseholdFlow.FhsaExcessTax
                            || f instanceof HouseholdFlow.RrspExcessTax
                            || f instanceof HouseholdFlow.RespExcessTax)) {
                books.booked.read(taxSchedule.rulesTablesUsed());
            }
            for (var person : plan.timeline().people()) {
                books.person(person.getId())
                        .findGiftByWillDue()
                        .filter(gift -> Year.from(gift.date()).equals(books.year))
                        .ifPresent(gift -> added.add(
                                gift.date().isBefore(from)
                                        ? gift.toBuilder().date(from).build()
                                        : gift));
            }
            added.addAll(workersBenefitAdvances.payments(
                    books.year, from, plan.timeline().people(), plan.events(), books.baseYearIncomes()));
            var inputs = inputs(books.context, books, books.year, from);
            var supplements = new ArrayList<HouseholdFlow.Scheduled>();
            benefits.forEach(schedule -> supplements.addAll(schedule.payments(inputs)));
            // The year's GIS and Allowances as booked, for a statement of estimated income a later year files.
            for (var person : plan.timeline().people()) {
                var ledger = books.person(person.getId());
                ledger.findScheduledIncome(books.year)
                        .ifPresent(income -> ledger.recordScheduledIncome(
                                books.year, income.withSupplements(person.getId(), supplements)));
            }
            added.addAll(supplements);
            added.addAll(state.debts.scheduledEvents(books.year));
            MoneyFlow.requireInRun(added, date -> Year.from(date).equals(books.year));
            added.sort(MoneyFlow.ON_THE_DAY);
            return added;
        }
    }

    /**
     * The year's separations: on the day a couple begins living apart, and on the day their union began when that was
     * in the year too, each one's income as booked before it goes to the tax, for the spouse amount (ITA s. 118(1)(a)
     * C.1: "income for the year while married ... and not so separated"). One the books can't see the couple together
     * in (from January 1, or before the projection's start) gives none.
     */
    private static final class Separations {

        private final HouseholdBooks books;
        private final YearEndTax tax;
        private final Deque<HouseholdFlow.Scheduled> benefits;
        private final Deque<Day> pending = new ArrayDeque<>();

        private final Map<LifeEvent.Separation, Map<PersonId, ReturnAmounts>> atUnion = new HashMap<>();
        private final Map<LifeEvent.Separation, Map<PersonId, Money>> premiumsAtUnion = new HashMap<>();

        Separations(
                HouseholdBooks books,
                YearEndTax tax,
                LifeEvents events,
                Deque<HouseholdFlow.Scheduled> benefits,
                LocalDate from) {
            this.books = books;
            this.tax = tax;
            this.benefits = benefits;
            var days = new ArrayList<Day>();
            for (var separation : events.separationsIn(books.year)) {
                if (separation.date().isAfter(from)) {
                    var union = events.getUnion(separation);
                    if (union.date().isAfter(from)) {
                        days.add(Day.builder()
                                .date(union.date())
                                .separation(separation)
                                .union(true)
                                .build());
                    }
                    days.add(Day.builder()
                            .date(separation.date())
                            .separation(separation)
                            .union(false)
                            .build());
                }
            }
            days.sort(comparing(Day::date));
            pending.addAll(days);
        }

        LocalDate before(LocalDate cursor, LocalDate until) {
            while (!pending.isEmpty() && !pending.peek().date().isAfter(until)) {
                var day = pending.removeFirst();
                while (!benefits.isEmpty() && benefits.peek().date().isBefore(day.date())) {
                    books.booked.book(benefits.removeFirst());
                }
                books.grow(cursor, day.date());
                cursor = day.date();
                var couple = List.of(day.separation().first(), day.separation().second());
                var income = new LinkedHashMap<PersonId, ReturnAmounts>();
                books.householdIncome.soFar().forEach((personId, amounts) -> {
                    if (couple.contains(personId)) {
                        income.put(personId, amounts);
                    }
                });
                var premiums = books.room().rrspContributionsAvailable(couple);
                if (day.union()) {
                    atUnion.put(day.separation(), income);
                    premiumsAtUnion.put(day.separation(), premiums);
                } else {
                    tax.separated(
                            books.year,
                            income,
                            atUnion.getOrDefault(day.separation(), Map.of()),
                            premiums,
                            premiumsAtUnion.getOrDefault(day.separation(), Map.of()));
                }
            }
            return cursor;
        }

        @Builder(toBuilder = true)
        private record Day(LocalDate date, LifeEvent.Separation separation, boolean union) {
            private Day {
                requireNonNull(date);
                requireNonNull(separation);
            }
        }
    }

    /** The year's flows with its pays before the start, which only its return reads (none but in the start year). */
    private static List<? extends HouseholdFlow> withPaidBeforeStart(
            List<HouseholdFlow.Income> paidBeforeStart, List<? extends HouseholdFlow> flows) {
        return paidBeforeStart.isEmpty()
                ? flows
                : Stream.concat(paidBeforeStart.stream(), flows.stream()).toList();
    }

    /**
     * The first's before the second's on a tie: a stable sort of the first followed by the second, without sorting the
     * year's payments again.
     */
    private static List<HouseholdFlow.Scheduled> merged(
            List<HouseholdFlow.Scheduled> first, List<HouseholdFlow.Scheduled> second) {
        var merged = new ArrayList<HouseholdFlow.Scheduled>(first.size() + second.size());
        int i = 0;
        int j = 0;
        while (i < first.size() && j < second.size()) {
            merged.add(
                    MoneyFlow.ON_THE_DAY.compare(second.get(j), first.get(i)) < 0 ? second.get(j++) : first.get(i++));
        }
        merged.addAll(first.subList(i, first.size()));
        merged.addAll(second.subList(j, second.size()));
        return merged;
    }

    /** Placed by day of the year and stage in one pass. */
    private static List<HouseholdFlow.Scheduled> onTheDay(List<HouseholdFlow.Scheduled> flows) {
        int stages = DayStage.values().length;
        int[] keys = new int[flows.size()];
        int[] next = new int[367 * stages + 1];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = key(flows.get(i), stages);
            next[keys[i] + 1]++;
        }
        for (int key = 1; key < next.length; key++) {
            next[key] += next[key - 1];
        }
        var sorted = new HouseholdFlow.Scheduled[flows.size()];
        for (int i = 0; i < keys.length; i++) {
            sorted[next[keys[i]]++] = flows.get(i);
        }
        return List.of(sorted);
    }

    @SuppressWarnings("EnumOrdinal")
    private static int key(HouseholdFlow.Scheduled flow, int stages) {
        return flow.date().getDayOfYear() * stages + flow.stage().ordinal();
    }

    /**
     * Bills (expenses, premiums, a corporation's share paid for it) due the same day from the same account are paid as
     * one, as a household pays its bills: a shortfall is funded once, as one withdrawal (and its withholding tier),
     * instead of once per bill. Each other payment is a group of its own.
     */
    static List<List<HouseholdFlow.Scheduled>> sameDayTogether(List<HouseholdFlow.Scheduled> payments) {
        int size = payments.size();
        var groups = new ArrayList<List<HouseholdFlow.Scheduled>>(size);
        for (int i = 0; i < size; ) {
            var first = payments.get(i);
            var from = first.findBillFrom();
            int end = i + 1;
            if (from.isPresent()) {
                var date = first.date();
                while (end < size
                        && payments.get(end).date().equals(date)
                        && payments.get(end).findBillFrom().equals(from)) {
                    end++;
                }
            }
            groups.add(payments.subList(i, end));
            i = end;
        }
        return groups;
    }

    private static List<List<List<HouseholdFlow.Scheduled>>> byDay(List<List<HouseholdFlow.Scheduled>> groups) {
        int size = groups.size();
        var days = new ArrayList<List<List<HouseholdFlow.Scheduled>>>(size);
        for (int i = 0; i < size; ) {
            var date = groups.get(i).getFirst().date();
            int end = i + 1;
            while (end < size && groups.get(end).getFirst().date().equals(date)) {
                end++;
            }
            days.add(groups.subList(i, end));
            i = end;
        }
        return days;
    }
}
