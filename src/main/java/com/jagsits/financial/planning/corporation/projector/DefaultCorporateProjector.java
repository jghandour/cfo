package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.groupingBy;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Every corporation's taxation years (ITA s. 249(1)(a): any year end, {@code taxYearEnd}), those ending together run
 * as a cohort ({@link CohortClosing}):
 * <ol>
 * <li>Each state opens its year ({@link CorporationState.Prepared#open}): income and costs accrue by days ({@link
 *     BusinessAccruals}), the HST kept in a quick-method year is added ({@link CorporateHst}), and the year is run by
 *     date ({@link CorporateYearRun}). Its tax payments are last year's balance owing and its instalments at last
 *     year's frequency (option 2: last year's tax), which the rounds below then mostly find right, so the year runs
 *     once.</li>
 * <li>The corporate tax calculator runs on the cohort together ({@link CorporateTaxRequests}). Each corporation,
 *     subsidiaries first, runs its year again with the round's tax payments when they changed; a closing corporation
 *     sells everything, settles its last tax and pays up the rest to its corporate shareholders as the calculator's
 *     wind-up pays it (its paid-up capital back, then dividends), which changes the payer's refund and the receiver's
 *     Part IV tax. This repeats until no run changes ({@link CohortRounds}).</li>
 * <li>Each closes the year: its accounts, notional accounts, losses and tax owing carry over; warnings are {@link
 *     CorporateWarnings}.</li>
 * </ol>
 * A simulation is its parts wired over what they share ({@link SimulationBooks}): the years run in step with the
 * household ({@link InStepRun}) or apart from it and past the plan's end ({@link ApartRun}), each cohort's close
 * ({@link CohortClosing}) with what it reads across year ends ({@link AcrossYearEnds}), the reassessments a later close
 * makes of returns filed on its figures ({@link ReassessmentsAcross}), the trusts' payouts by date ({@link
 * TrustPayoutsByDate}), the years open at a December 31 valued ({@link OpenYearValuation}), and the household's years
 * assembled from the cohorts ({@link CalendarYears}).
 */
class DefaultCorporateProjector implements CorporateProjector {

    /**
     * More than the distinct requests a projection's runs (or a shared search/stress session's runs) ask of the
     * corporate tax calculator.
     */
    private static final int ASKED_A_PROJECTION = 4_000;

    private final CorporateTaxCalculator calculator;
    private final CorporateTaxRules rules;
    private final CapitalPropertyRules capitalPropertyRules;

    private final CorporateHst hst;

    private final PayrollCalculator payrollCalculator;

    DefaultCorporateProjector(
            CorporateTaxCalculator calculator,
            CorporateTaxRules rules,
            CapitalPropertyRules capitalPropertyRules,
            HstCalculator hstCalculator,
            PayrollCalculator payrollCalculator) {
        this.calculator = calculator;
        this.rules = rules;
        this.capitalPropertyRules = capitalPropertyRules;
        this.hst = new CorporateHst(hstCalculator);
        this.payrollCalculator = payrollCalculator;
    }

    @Override
    public CorporateCaches caches() {
        return new CorporateCaches(
                new RequestCache<>(calculator::calculate, ASKED_A_PROJECTION),
                CorporateTaxPayments.instalmentsCache(rules));
    }

    @Override
    public CorporateSimulation project(
            CorporatePlan plan,
            CorporatePolicies policies,
            CorporateWindUps windUps,
            CorporateRound round,
            List<CorporateFlow.Scheduled> flows,
            CorporateCaches caches) {
        var simulation = start(plan, policies, windUps, round, caches);
        var byYear = flows.stream().collect(groupingBy(f -> Year.from(f.date())));
        plan.timeline()
                .years()
                .forEach(year -> simulation.yearEnded(year, byYear.getOrDefault(year, List.of()), LoansNotRepaid.NONE));
        return simulation;
    }

    @Override
    public CorporateSimulation start(
            CorporatePlan plan,
            CorporatePolicies policies,
            CorporateWindUps windUps,
            CorporateRound round,
            CorporateCaches caches) {
        return new Simulation(plan, policies, windUps, round, caches);
    }

    private final class Simulation implements CorporateSimulation {
        private final Timeline timeline;
        private final List<Corporation> order;
        private final Map<CorporationId, CorporationState> states = new LinkedHashMap<>();
        /**
         * What the corporations are worth at each year's end asked of, kept: a closed year's is of what stood at its
         * close (its filed years, a wind-up's preceding years, the freezes the run first valued), and a year asks it
         * for its own groups, the next year's and each redemption of frozen shares.
         */
        @ByCalendarYear("the household's year end, December 31, whatever each corporation's year end")
        private final Map<Year, Associations.Worth> yearEndWorth = new HashMap<>();

        private final CorporateReworks reworks;
        private final CorporatePayrolls payrolls;
        private final InterCorporateLoanBook loanBook;
        private final TaxationYears taxationYears;
        private final OpenYears yearsOpen;
        private final DividendRoom room;
        private final TrustPayoutsByDate payoutsByDate;
        private final ReassessmentsAcross reassessmentsAcross;
        private final CalendarYears calendarYears;
        private final InStepRun inStep;
        private final ApartRun apartRun;

        Simulation(
                CorporatePlan plan,
                CorporatePolicies policies,
                CorporateWindUps windUps,
                CorporateRound round,
                CorporateCaches caches) {
            var corporations = plan.corporations();
            var events = plan.events();
            var shareholders = plan.shareholders();
            var market = plan.market();
            var yearEndValues = round.yearEndValues();
            var elections = round.elections();
            var trades = round.trades();
            var trustPayouts = round.trustPayouts();
            timeline = plan.timeline();
            reworks = new CorporateReworks(calculator, corporations, caches.returns(), states, trades);
            var graph = OwnershipGraph.of(corporations, events, shareholders, trustPayouts);
            var associations = plan.associations().valuedBy(timeline.getStartYear(), y -> {
                // Not computeIfAbsent: valuing a year end may ask the one before's.
                var known = yearEndWorth.get(y);
                if (known == null) {
                    known = yearEndValues.of(filedThrough(y), this);
                    yearEndWorth.put(y, known);
                }
                return known;
            });
            loanBook = new InterCorporateLoanBook(
                    plan.interCorporateLoans(), timeline, events, associations, corporations, elections);
            payrolls = new CorporatePayrolls(
                    payrollCalculator,
                    corporations,
                    market,
                    timeline.getStartYear(),
                    events,
                    associations,
                    new MonthlyWithholding(corporations, timeline.getStartYear(), events, shareholders, associations),
                    round.payrolls());
            order = graph.payersFirst();
            var books = SimulationBooks.builder()
                    .corporations(corporations)
                    .order(order)
                    .market(market)
                    .lawChanges(plan.lawChanges())
                    .timeline(timeline)
                    .events(events)
                    .graph(graph)
                    .associations(associations)
                    .shareholders(shareholders)
                    .dividendPools(policies.dividendPools())
                    .states(states)
                    .taxCache(caches.returns())
                    .instalmentsCache(caches.instalments())
                    .trades(trades)
                    .reworks(reworks)
                    .elections(elections)
                    .payrolls(payrolls)
                    .loanBook(loanBook)
                    .trustPayouts(trustPayouts)
                    .rules(rules)
                    .capitalPropertyRules(capitalPropertyRules)
                    .hst(hst.withExtraAssociates(plan.extraHstAssociatesOrNone()))
                    .build();
            var facts = new CorporationFacts(books);
            corporations.forEach(c -> states.put(
                    c.getId(),
                    new CorporationState(
                            facts.facts(c, windUps),
                            policies,
                            market,
                            trades,
                            loanBook,
                            new CorporateDebtBook(
                                    c,
                                    plan.primeRate(),
                                    plan.propertyValueOrNone(),
                                    plan.staticPropertyEncumbranceOrNone(),
                                    plan.timeline().startDate(),
                                    com.jagsits.financial.common.Years.lastDay(
                                            plan.timeline().getLastYear()),
                                    plan.events()),
                            plan.propertyValueOrNone(),
                            plan.propertyBasisOrNone(),
                            plan.staticDebtBalanceOrNone())));
            taxationYears = new TaxationYears(books);
            yearsOpen = new OpenYears(books, taxationYears);
            room = new DividendRoom(books, taxationYears);
            payoutsByDate = new TrustPayoutsByDate(books, taxationYears, yearsOpen);
            var acrossYearEnds = new AcrossYearEnds(books, taxationYears, yearsOpen, payoutsByDate);
            reassessmentsAcross = new ReassessmentsAcross(books, taxationYears, yearsOpen);
            var cohortClosing = new CohortClosing(
                    books, taxationYears, yearsOpen, payoutsByDate, acrossYearEnds, reassessmentsAcross, room);
            var valuation = new OpenYearValuation(books, taxationYears, payoutsByDate, cohortClosing, yearsOpen);
            calendarYears = new CalendarYears(books, taxationYears);
            inStep = new InStepRun(
                    books, taxationYears, yearsOpen, room, payoutsByDate, valuation, cohortClosing, calendarYears);
            apartRun = new ApartRun(books, taxationYears, yearsOpen, room, valuation, cohortClosing, calendarYears);
        }

        /** The years filed through this one, the plan's and those run past its end; it must have been filed. */
        private List<CorporationsYear> filedThrough(Year year) {
            var all = new ArrayList<>(calendarYears.filed());
            all.addAll(apartRun.ranToYears());
            for (int i = 0; i < all.size(); i++) {
                if (all.get(i).year().equals(year)) {
                    return List.copyOf(all.subList(0, i + 1));
                }
            }
            throw new IllegalStateException(year + " isn't filed yet");
        }

        /** A year of the plan ended: in step with the household where it started the year, else apart from it. */
        @Override
        public CorporationsYear yearEnded(
                Year y, List<CorporateFlow.Scheduled> scheduled, LoansNotRepaid loansNotRepaid) {
            if (y.isAfter(timeline.getLastYear())) {
                throw new IllegalStateException(y + " is past the plan's end: its years are runTo's");
            }
            // The year's corporations: one an earlier death's estate wound up by its January 1 has no year in it.
            var corporations = taxationYears.corporationsIn(y);
            if (corporations.isEmpty()) {
                return calendarYears.assemble(y, List.of());
            }
            var inStepYear = inStep.yearEnded(y, scheduled, loansNotRepaid);
            if (inStepYear.isPresent()) {
                return inStepYear.get();
            }
            var order = this.order.stream().filter(corporations::contains).toList();
            var flows = new ArrayList<>(scheduled);
            loanBook.prepareYear(y, null);
            return apartRun.apart(y, corporations, order, flows, payrolls.year(y, flows), loansNotRepaid);
        }

        @Override
        public List<CorporationsYear> runTo(LocalDate windUpDay, List<CorporateFlow.Scheduled> flows) {
            return apartRun.runTo(windUpDay, flows);
        }

        @Override
        public void startHouseholdYear(Year y, List<CorporateFlow.Scheduled> known) {
            inStep.startHouseholdYear(y, known);
        }

        @Override
        public LocalDate nextLastDay() {
            return inStep.nextLastDay();
        }

        @Override
        public Map<CorporationId, TaxYear> closeBefore(
                LocalDate day,
                List<CorporateFlow.Scheduled> before,
                Set<CorporationId> unknown,
                LoansNotRepaid loansNotRepaid) {
            return inStep.closeBefore(day, before, unknown, loansNotRepaid);
        }

        @Override
        public void advance(LocalDate day, List<CorporateFlow.Scheduled> before, Set<CorporationId> unknown) {
            inStep.advance(day, before, unknown);
        }

        @Override
        public @Nullable Money cdaBelowOpening(
                CorporationId corporationId, LocalDate day, List<CorporateFlow.Scheduled> before, Money paid) {
            return inStep.cdaBelowOpening(corporationId, day, before, paid);
        }

        @Override
        public void unquoted(CorporationId corporationId, LocalDate day) {
            inStep.unquoted(corporationId, day);
        }

        @Override
        public @Nullable Money netAssetsOn(
                CorporationId corporationId, LocalDate day, List<CorporateFlow.Scheduled> before) {
            return inStep.netAssetsOn(corporationId, day, before);
        }

        @Override
        public Money realPropertyLessStaticDebt(CorporationId corporationId, LocalDate day) {
            var state = states.get(corporationId);
            return state == null ? Money.ZERO : state.realPropertyValueOn(day).minus(state.staticBankDebtOn(day));
        }

        @Override
        public List<DividendReceived> receivedOnShares(CorporationId corporationId) {
            var state = states.get(corporationId);
            return state == null ? List.of() : state.personsDividends().earlier();
        }

        @Override
        public List<DividendReceived> receivedOnSharesThroughDeaths(CorporationId corporationId) {
            var state = states.get(corporationId);
            return state == null ? List.of() : state.personsDividends().throughDeaths();
        }

        @Override
        public void receivedByPeople(CorporationId corporationId, TaxYear taxYear, List<DividendReceived> received) {
            var state = states.get(corporationId);
            if (state != null) {
                state.personsDividends().household(taxYear, received);
            }
        }

        @Override
        public void receivedByPeople(Year y, List<DividendReceived> received) {
            for (var entry : states.entrySet()) {
                var id = entry.getKey();
                var taxYear = entry.getValue().taxYearEndingIn(y);
                if (!taxYear.end().equals(Years.lastDay(y))) {
                    // Its years end on another day: the household gave none of its receipts here (LockstepFunding gives
                    // them by taxation year), and its year ending in y closed before y's end.
                    continue;
                }
                entry.getValue()
                        .personsDividends()
                        .household(
                                taxYear,
                                received.stream()
                                        .filter(r -> r.payerId().equals(id))
                                        .toList());
            }
        }

        @Override
        public List<CorporateTaxRequest> precedingYears(Year windUpYear) {
            return reworks.precedingYears(windUpYear);
        }

        @Override
        public List<CorporationsYear> years() {
            return calendarYears.years();
        }

        @Override
        public LocalDate lastDayOf(CorporationId id, TaxYear taxYear) {
            return taxationYears.lastDayOf(id, taxYear);
        }

        @Override
        public TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
            return taxationYears.taxYearOf(corporationId, day);
        }

        @Override
        public DividendCapacity dividendCapacity(
                CorporationId corporationId, TaxYear taxYear, List<CorporateFlow.Scheduled> flows) {
            return room.dividendCapacity(corporationId, taxYear, flows);
        }

        @Override
        public List<DividendToPerson> dividendsToPeople(Year year) {
            return room.dividendsToPeople(year);
        }

        @Override
        public List<CorporateFlow.Scheduled> dividendsToTrusts(Year year) {
            return room.dividendsToTrusts(year);
        }

        @Override
        public Money loanRepaymentCapacity(CorporationId corporationId, TaxYear taxYear) {
            return room.loanRepaymentCapacity(corporationId, taxYear);
        }

        @Override
        public Money loanOwed(AccountId loanAccountId, Year year) {
            return room.loanOwed(loanAccountId, year);
        }

        @Override
        public Money loanOwed(AccountId loanAccountId, TaxYear taxYear) {
            return room.loanOwed(loanAccountId, taxYear);
        }

        @Override
        public Money dividendSolvencyStatedCapitalFloor(CorporationId corporationId, Year year) {
            return room.dividendSolvencyStatedCapitalFloor(corporationId, year);
        }

        @Override
        public Money statedCapitalLeft(CorporationId corporationId, Year year) {
            return room.statedCapitalLeft(corporationId, year);
        }

        @Override
        public @Nullable Snapshot snapshot() {
            if (yearsOpen.hasBegunApart() || !inStep.isIdle() || !apartRun.isIdle()) {
                return null;
            }
            var stateSnapshots = new LinkedHashMap<CorporationId, CorporationState.Snapshot>(states.size());
            states.forEach((id, state) -> stateSnapshots.put(id, state.snapshot()));
            return new SimulationSnapshot(
                    stateSnapshots,
                    new HashMap<>(yearEndWorth),
                    reworks.snapshot(),
                    payrolls.snapshot(),
                    loanBook.snapshot(),
                    calendarYears.snapshot(),
                    payoutsByDate.snapshot(),
                    reassessmentsAcross.snapshot(),
                    yearsOpen.snapshot());
        }

        @Override
        public void restore(Snapshot snapshot) {
            if (!(snapshot instanceof SimulationSnapshot s)) {
                throw new IllegalArgumentException(
                        "Unexpected snapshot type: " + snapshot.getClass().getName());
            }
            s.states.forEach((id, stateSnapshot) -> getRequired(states, id).restore(stateSnapshot, states));
            yearEndWorth.clear();
            yearEndWorth.putAll(s.yearEndWorth);
            reworks.restore(s.reworks);
            payrolls.restore(s.payrolls);
            loanBook.restore(s.loanBook);
            calendarYears.restore(s.calendarYears);
            payoutsByDate.restore(s.payoutsByDate);
            reassessmentsAcross.restore(s.reassessmentsAcross);
            yearsOpen.restore(s.yearsOpen);
            inStep.resetTransient();
            apartRun.resetTransient();
        }
    }

    @RequiredArgsConstructor
    private static final class SimulationSnapshot implements CorporateSimulation.Snapshot {
        private final Map<CorporationId, CorporationState.Snapshot> states;

        @ByCalendarYear("the household's year end, December 31, whatever each corporation's year end")
        private final Map<Year, Associations.Worth> yearEndWorth;

        private final CorporateReworks.Snapshot reworks;
        private final CorporatePayrolls.Snapshot payrolls;
        private final InterCorporateLoanBook.Snapshot loanBook;
        private final CalendarYears.Snapshot calendarYears;
        private final TrustPayoutsByDate.Snapshot payoutsByDate;
        private final ReassessmentsAcross.Snapshot reassessmentsAcross;
        private final OpenYears.Snapshot yearsOpen;
    }
}
