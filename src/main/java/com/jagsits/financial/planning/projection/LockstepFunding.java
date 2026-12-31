package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.groupingBy;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporateSimulation;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.LoansNotRepaid;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.CdaRoom;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.funding.FreezeRedemptions;
import com.jagsits.financial.planning.household.funding.TrustPaying;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.shareholder.ShareholderLoans;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Funding corporations run in step with the household: a year's dividend capacity is the corporation's
 * ({@link CorporateSimulation#dividendCapacity}) and a shareholder loan's balance what it owed at the year's start, and
 * when the household's year ends the corporations run it with that year's flows and the dividends and loan repayments
 * the household took, each on the day it was taken. A corporation's loan repayments in a year, SCHEDULED first (by
 * date) and then ON_DEMAND draws, share its {@link CorporateSimulation#loanRepaymentCapacity}; what a SCHEDULED date
 * can't repay is due on the loan's next one. At a shareholder's death each of their loans is called: what it owes then
 * is repaid as far as what's left of that capacity allows, and the rest stays owed.
 */
final class LockstepFunding implements CorporateFunding {
    private final CorporateSimulation simulation;
    private final Map<Year, List<CorporateFlow.Scheduled>> baseFlows;
    private final Map<Year, List<ShareholderLoans.Repayment>> scheduled;
    private final Map<Year, List<ShareholderLoans.Call>> calls;
    private final DrawLimits limits;
    /**
     * corporationId → its stated capital, which its dividends mustn't leave its assets short of (the solvency test).
     */
    private final Map<CorporationId, Money> statedCapital;

    private final TrustPaying trustPaying;
    /** What the trusts pay the plan's corporations of the household's draws, booked in step with them. */
    private final TrustPayoutsToCorporations trustPayouts;

    private final FreezeRedemptions freezeRedemptions;

    private final List<CorporationsYear> years = new ArrayList<>();
    /** The SCHEDULED loan → what it still owes (a date's shortfall and a death's), due on its next date. */
    private final Map<AccountId, Money> unpaid = new HashMap<>();

    /**
     * SCHEDULED loan → what each of its dates couldn't repay (the corporation's warning, at the close of its taxation
     * year holding the date), every year's so far.
     */
    private final Map<AccountId, NavigableMap<LocalDate, Money>> scheduledNotRepaid = new HashMap<>();
    /**
     * Loan → what the household's funding order or a death's call asked of it each day that it couldn't repay, of the
     * household's years ended: a day of a taxation year still open then is warned of at that year's close.
     */
    private final Map<AccountId, NavigableMap<LocalDate, Money>> askedNotRepaid = new HashMap<>();

    private @Nullable YearInProgress current;
    /** The household's draws so far in the year running: none where the household isn't run with them. */
    private @Nullable Supplier<AccountSimulation.Drawn> drawnSoFar;
    /** Each taxpayer's dividends from a corporation in its taxation year in the year running (a segment's receipts). */
    private BiFunction<CorporationId, TaxYear, List<DividendReceived>> receivedIn = (_, _) -> List.of();
    /**
     * corporationId → its taxation year open past the household's last year end and what the household drew on it in
     * that year's days then, for its close.
     */
    private final Map<CorporationId, YearsDraws> carried = new HashMap<>();

    /**
     * What is decided and cached while one year runs, made when it starts with the limits its dividends need.
     */
    @RequiredArgsConstructor
    private static final class YearInProgress {
        private final Year year;
        /**
         * corporationId → personId → the most its dividends may pay them this year (DividendLimits).
         */
        private final Map<CorporationId, Map<PersonId, Money>> recipientLimits;
        /**
         * corporationId → its taxation years holding the days asked so far, each made once a household year: the
         * household's searches ask for a capacity constantly, by the day, and find its year here without allocating.
         */
        private final Map<CorporationId, List<CorporationYear>> corporationYears = new HashMap<>();
        /**
         * The flows decided as it starts: its SCHEDULED repayments, and its class dividends out of pools paid to
         * people.
         */
        private final List<CorporateFlow.Scheduled> decidedFlows = new ArrayList<>();
        /**
         * Loan called at a death this year → what it owed then, the most the household repays of it.
         */
        private final Map<AccountId, Money> called = new HashMap<>();
        /** The household's day: what it asks is asked on it or later; none before its first payment day. */
        private @Nullable LocalDate today;
        /** The day the CDA was last quoted on, the year's flows before it and its quotes, by what the day paid. */
        private @Nullable LocalDate quotedOn;

        private @Nullable DrawnBefore before;
        private final Map<CorporationId, Map<Money, @Nullable Money>> quotes = new HashMap<>();
        /**
         * (corporationId, taxYear) → the last day of its taxation year closed within the household's year: no day
         * through it is asked of any more.
         */
        private final Map<ClosedKey, LocalDate> closedThrough = new HashMap<>();
        /**
         * (corporationId, taxYear) → the household's segment of its taxation year closed within the household's year,
         * as frozen at the close (freezeClosing): none where every year ends December 31.
         */
        private final Map<ClosedKey, YearsDraws> closedSegments = new LinkedHashMap<>();
    }

    @Builder
    private record ClosedKey(CorporationId corporationId, TaxYear taxYear) {
        ClosedKey {
            requireNonNull(corporationId);
            requireNonNull(taxYear);
        }

        static ClosedKey of(CorporationId corporationId, TaxYear taxYear) {
            return ClosedKey.builder()
                    .corporationId(corporationId)
                    .taxYear(taxYear)
                    .build();
        }
    }

    /**
     * What the household drew on a corporation in one of its taxation years, as far as the household's years have run:
     * its draws (dividends, capital returned and the loan repayments it drew), its dividends alone, each taxpayer's
     * dividends as typed (receipts, which its close counts against a loss on its shares), every repayment of its loans
     * by loan (a SCHEDULED date's, the funding order's draws and a death's call: what its year can repay is less them,
     * and what a loan owes, whichever of the household's years asks) and, for a segment frozen at its close, the flows
     * it gave the close (its dividends and the other holders' parts), against which the household's year end checks it.
     */
    @Builder(toBuilder = true)
    private record YearsDraws(
            TaxYear taxYear,
            Money drawn,
            Money dividends,
            Map<AccountId, Money> loansRepaid,
            List<DividendReceived> receipts,
            List<CorporateFlow.Scheduled> flows) {
        YearsDraws {
            requireNonNull(taxYear);
            requireNonNull(drawn);
            requireNonNull(dividends);
            loansRepaid = Map.copyOf(loansRepaid);
            receipts = List.copyOf(receipts);
            flows = List.copyOf(flows);
        }

        /** These with what an earlier household year drew in the same taxation year before them. */
        YearsDraws after(@Nullable YearsDraws earlier) {
            if (earlier == null) {
                return this;
            }
            if (!earlier.taxYear.equals(taxYear)) {
                throw new IllegalStateException("Draws of the taxation year from " + earlier.taxYear.start()
                        + " carried to one from " + taxYear.start());
            }
            var all = new ArrayList<>(earlier.receipts);
            all.addAll(receipts);
            var repaid = new HashMap<>(earlier.loansRepaid);
            loansRepaid.forEach((loan, amount) -> repaid.merge(loan, amount, Money::plus));
            return toBuilder()
                    .drawn(earlier.drawn.plus(drawn))
                    .dividends(earlier.dividends.plus(dividends))
                    .loansRepaid(repaid)
                    .receipts(all)
                    .build();
        }

        /** What the corporation repaid on its loans in the year, all of them together. */
        Money repaidOnLoans() {
            return Money.sum(loansRepaid.values());
        }
    }

    /**
     * A corporation's taxation year holding some of the household's year: its dividend capacity, and what it can still
     * repay on its loans once its SCHEDULED repayments are, each worked out when first asked.
     */
    @RequiredArgsConstructor
    private static final class CorporationYear {
        private final TaxYear taxYear;
        private @Nullable DividendCapacity capacity;
        private @Nullable Money repayable;
        private Money scheduledRepaid = Money.ZERO;
    }

    LockstepFunding(
            CorporateSimulation simulation,
            List<CorporateFlow.Scheduled> baseFlows,
            List<ShareholderLoans.Repayment> scheduled,
            List<ShareholderLoans.Call> calls,
            DrawLimits limits,
            Map<CorporationId, Money> statedCapital,
            TrustPaying trustPaying,
            TrustPayoutsToCorporations trustPayouts,
            FreezeRedemptions freezeRedemptions) {
        this.trustPaying = trustPaying;
        this.trustPayouts = trustPayouts;
        this.freezeRedemptions = freezeRedemptions;
        this.simulation = simulation;
        this.baseFlows = baseFlows.stream().collect(groupingBy(f -> Year.from(f.date())));
        this.scheduled = scheduled.stream().collect(groupingBy(r -> Year.from(r.date())));
        this.calls = calls.stream().collect(groupingBy(c -> Year.from(c.date())));
        this.limits = limits;
        this.statedCapital = statedCapital;
    }

    @Override
    public TrustPaying trustPaying() {
        return trustPaying;
    }

    @Override
    public FreezeRedemptions freezeRedemptions() {
        return freezeRedemptions;
    }

    @Override
    public TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
        return corporationYear(running(day), corporationId, day).taxYear;
    }

    @Override
    public DividendCapacity capacity(CorporationId corporationId, LocalDate day) {
        var running = running(day);
        refuseClosed(running, corporationId, day);
        var corporationYear = corporationYear(running, corporationId, day);
        var capacity = corporationYear.capacity;
        if (capacity == null) {
            capacity = capacity(running, corporationId, corporationYear.taxYear);
            corporationYear.capacity = capacity;
        }
        return capacity;
    }

    /**
     * The taxation year's capacity, from the corporation's state at its last close less the year's declared dividends,
     * whichever of the household's years asks: what the household drew on it in its year before (a year ending on
     * another day than December 31) isn't taken off here, the household's own books carrying it into the year (its
     * pools' use, its tiers and its cash: DividendTyping, FundingTiers' {@code EarlierDraws}), as they count the
     * year's own draws.
     */
    private DividendCapacity capacity(YearInProgress running, CorporationId id, TaxYear taxYear) {
        var capacity = simulation.dividendCapacity(id, taxYear, baseFlowsIn(running.year, taxYear));
        CdaRoom room = (day, paid) -> cdaBelowOpening(running, id, day, paid);
        return capacity.toBuilder()
                .tranches(withRoom(capacity.tranches(), room))
                .topUpTranches(withRoom(capacity.topUpTranches(), room))
                .maximum(limits.find(id, taxYear).map(capacity.maximum()::min).orElse(capacity.maximum()))
                .recipientLimits(running.recipientLimits.getOrDefault(id, Map.of()))
                .build();
    }

    /**
     * The plan's base flows of every household year the taxation year has days in, which its declared dividends are
     * among: the household year's own list where the taxation year is within it (every year ending December 31).
     */
    private List<CorporateFlow.Scheduled> baseFlowsIn(Year year, TaxYear taxYear) {
        var first = Year.from(taxYear.start());
        var last = Year.from(taxYear.end());
        if (first.equals(year) && last.equals(year)) {
            return baseFlows.getOrDefault(year, List.of());
        }
        var flows = new ArrayList<CorporateFlow.Scheduled>();
        for (var y = first; !y.isAfter(last); y = y.plusYears(1)) {
            flows.addAll(baseFlows.getOrDefault(y, List.of()));
        }
        return flows;
    }

    /** A day of a taxation year of the corporation's closed within the household's year: it takes nothing more. */
    private static void refuseClosed(YearInProgress running, CorporationId corporationId, LocalDate day) {
        for (var entry : running.closedThrough.entrySet()) {
            var key = entry.getKey();
            if (key.corporationId().equals(corporationId) && !day.isAfter(entry.getValue())) {
                throw new IllegalStateException(corporationId + "'s taxation year holding " + day + " closed on "
                        + entry.getValue() + ": nothing more is asked of it");
            }
        }
    }

    /**
     * The corporation's taxation year holding the day, made the first time one of its days is asked in the household's
     * year and found among those after.
     */
    private CorporationYear corporationYear(YearInProgress running, CorporationId corporationId, LocalDate day) {
        var years = running.corporationYears.get(corporationId);
        if (years == null) {
            years = new ArrayList<>(1);
            running.corporationYears.put(corporationId, years);
        }
        // By index: no iterator per ask.
        for (int i = 0; i < years.size(); i++) {
            if (years.get(i).taxYear.contains(day)) {
                return years.get(i);
            }
        }
        var corporationYear = new CorporationYear(simulation.taxYearOf(corporationId, day));
        years.add(corporationYear);
        return corporationYear;
    }

    /** What each person received on the corporation's shares in the years stepped so far (s. 112(3)(a)). */
    List<DividendReceived> receivedOnShares(CorporationId corporationId) {
        return simulation.receivedOnShares(corporationId);
    }

    List<DividendReceived> receivedOnSharesThroughDeaths(CorporationId corporationId) {
        return simulation.receivedOnSharesThroughDeaths(corporationId);
    }

    @Override
    public Money loanOwed(AccountId loanAccountId, Year year) {
        return simulation.loanOwed(loanAccountId, year);
    }

    @Override
    public Money loanOwedIn(CorporationId corporationId, AccountId loanAccountId, LocalDate day) {
        var running = running(day);
        refuseClosed(running, corporationId, day);
        return simulation.loanOwed(loanAccountId, corporationYear(running, corporationId, day).taxYear);
    }

    @Override
    public Money loanRepayable(CorporationId corporationId, LocalDate day) {
        var running = running(day);
        refuseClosed(running, corporationId, day);
        var corporationYear = corporationYear(running, corporationId, day);
        var repayable = corporationYear.repayable;
        if (repayable == null) {
            Money capacity = simulation.loanRepaymentCapacity(corporationId, corporationYear.taxYear);
            repayable = limits.find(corporationId, corporationYear.taxYear)
                    .map(capacity::min)
                    .orElse(capacity);
            // A taxation year open across the household's year end (one ending on another day than December 31): what
            // it can repay is its last close's, the same close the household's year before asked it from, less what
            // it repaid on its loans on its days then; this year's repayments come off as a year's own do (repaid,
            // and the household's books).
            var earlier = carried.get(corporationId);
            if (earlier != null && earlier.taxYear().equals(corporationYear.taxYear)) {
                repayable = repayable.minus(earlier.repaidOnLoans());
                // Every repayment of the year before came out of this same amount (a SCHEDULED date's, a draw's and a
                // call's are each held to what was left of it), asked from the same close and the same limit: more
                // repaid than it means the two years read different closes.
                if (repayable.isNegative()) {
                    throw new IllegalStateException(corporationId + " repaid " + earlier.repaidOnLoans()
                            + " on its loans in its taxation year from "
                            + earlier.taxYear().start()
                            + " in the household's year before, more than the year can repay");
                }
            }
            corporationYear.repayable = repayable;
        }
        return repayable;
    }

    /** What the corporation repaid on a SCHEDULED date, out of what its taxation year holding the date can repay. */
    private void repaid(YearInProgress running, CorporationId corporationId, LocalDate day, Money paid) {
        var corporationYear = corporationYear(running, corporationId, day);
        corporationYear.repayable = requireNonNull(corporationYear.repayable).minus(paid);
        corporationYear.scheduledRepaid = corporationYear.scheduledRepaid.plus(paid);
    }

    /**
     * The corporation's taxation year ending in the household's {@code year}: the one holding its January 1, which ends
     * on the corporation's first year end on or after that day.
     */
    private TaxYear endingIn(CorporationId corporationId, Year year) {
        return simulation.taxYearOf(corporationId, year.atDay(1));
    }

    /**
     * Starts the year with the most each corporation's dividends may pay each person, and decides its SCHEDULED loan
     * repayments: each date repays what's due (its year end's credits and what earlier dates couldn't), as far as the
     * corporation can; and, in date order with them, the loans called at a death, each for what it owes then (the
     * household repays what the corporation can).
     */
    List<HouseholdFlow.Scheduled> startYear(Year year, Map<CorporationId, Map<PersonId, Money>> recipientLimits) {
        var running = new YearInProgress(year, recipientLimits);
        current = running;
        var decided = new ArrayList<HouseholdFlow.Scheduled>();
        var deaths = new ArrayDeque<>(calls.getOrDefault(year, List.of()));
        var paidInTaxYear = new HashMap<AccountId, Map<TaxYear, Money>>();
        for (var r : scheduled.getOrDefault(year, List.of())) {
            while (!deaths.isEmpty() && deaths.peek().date().isBefore(r.date())) {
                call(running, deaths.removeFirst(), paidInTaxYear).ifPresent(decided::add);
            }
            Money due = r.credits().plus(unpaid.getOrDefault(r.loanAccountId(), Money.ZERO));
            Money paid = due.min(loanRepayable(r.corporationId(), r.date()));
            if (!paid.isPositive()) {
                paid = Money.ZERO;
            }
            unpaid.put(r.loanAccountId(), due.minus(paid));
            if (due.minus(paid).isPositive()) {
                scheduledNotRepaid
                        .computeIfAbsent(r.loanAccountId(), _ -> new TreeMap<>())
                        .merge(r.date(), due.minus(paid), Money::plus);
            }
            repaid(running, r.corporationId(), r.date(), paid);
            paidInTaxYear
                    .computeIfAbsent(r.loanAccountId(), _ -> new HashMap<>())
                    .merge(taxYearOf(r.corporationId(), r.date()), paid, Money::plus);
            if (paid.isPositive()) {
                running.decidedFlows.add(CorporateFlow.LoanRepayment.builder()
                        .date(r.date())
                        .amount(paid)
                        .corporationId(r.corporationId())
                        .loanAccountId(r.loanAccountId())
                        .build());
                var recipients = r.recipients();
                if (!recipients.isEmpty()) {
                    Money share = paid.dividedBy(recipients.size()).toMoney(Precision.CENTS, RoundingMode.DOWN);
                    Money remainder = paid.minus(share.times(recipients.size()));
                    for (int i = 0; i < recipients.size(); i++) {
                        Money part = i == 0 ? share.plus(remainder) : share;
                        if (!part.isPositive()) {
                            continue;
                        }
                        decided.add(HouseholdFlow.Deposit.builder()
                                .date(r.date())
                                .amount(part)
                                .toAccountId(recipients.get(i))
                                .reason(HouseholdFlow.Reason.LOAN_REPAYMENT)
                                .origin(FlowOrigin.SCHEDULED)
                                .character(TaxCharacter.NON_TAXABLE)
                                .loanAccountId(r.loanAccountId())
                                .payerId(r.corporationId())
                                .build());
                    }
                }
            }
        }
        deaths.forEach(c -> call(running, c, paidInTaxYear).ifPresent(decided::add));
        return decided;
    }

    @Override
    public void dayStarted(LocalDate day) {
        var running = running(day);
        var today = running.today;
        if (today != null && day.isBefore(today)) {
            throw new IllegalStateException("The household's day went back from " + today + " to " + day);
        }
        // The corporations' year opened as the household's first day starts, its flows decided as it started known;
        // then run through the days before each month's first that the household reaches, the draws on them booked.
        if (today == null) {
            var known = new ArrayList<>(baseFlows.getOrDefault(running.year, List.of()));
            known.addAll(running.decidedFlows);
            simulation.startHouseholdYear(running.year, known);
        }
        // A corporation's year that ended before the day (a June 30 year) closes first: after its last day's draws,
        // before the day's, its next year then quoted from its close. Never where every year ends December 31.
        DrawnBefore before = null;
        boolean closed = drawnSoFar != null && simulation.nextLastDay().isBefore(day);
        if (closed) {
            before = drawnBefore(day);
            var given = freezeClosing(running, day, before);
            // What the loans couldn't repay as known by the day: the years' before and this year's so far.
            var asked = new HashMap<>(askedNotRepaid);
            requireNonNull(drawnSoFar).get().loansNotRepaid().forEach((loan, byDate) -> {
                var all = new TreeMap<>(asked.getOrDefault(loan, Collections.emptyNavigableMap()));
                all.putAll(byDate);
                asked.put(loan, all);
            });
            var notRepaid = LoansNotRepaid.builder()
                    .scheduled(scheduledNotRepaid)
                    .asked(asked)
                    .build();
            closedBefore(running, simulation.closeBefore(day, given.flows(), given.unknown(), notRepaid));
        }
        if (drawnSoFar != null
                && (closed || (today != null && !YearMonth.from(day).equals(YearMonth.from(today))))) {
            if (before == null) {
                before = drawnBefore(day);
            }
            simulation.advance(day, before.flows(), before.unknown());
        }
        running.today = day;
    }

    /**
     * Freezes the household's segment of each corporation's taxation year ending before the day, which the simulation
     * closes next (closeBefore): its year's draws, as the household's split has them on the days they were typed (each
     * worked out of its own days, its s. 185.1(2) election each day's: DividendLedger.inSegments), its capital
     * returned and the loan repayments drawn in it, its taxpayers' receipts given the simulation for its close
     * (receivedByPeople, with what an earlier household year drew in it) and the flows it gives the close kept
     * (closedSegments). Its days must be typed by day: otherwise it throws, naming the year. A payer whose draws aren't
     * typed by day ({@code before}'s unknown) gives the closing corporation its parts dated in its year all the same,
     * each worked out on its day (DividendSplit.ToHolder), the payer's later sharing reaching none of them. Returns the
     * flows before the day with the closing corporations' own, none of them among the unknown.
     */
    private DrawnBefore freezeClosing(YearInProgress running, LocalDate day, DrawnBefore before) {
        var soFar = requireNonNull(drawnSoFar).get();
        var since = running.today != null ? running.today : running.year.atDay(1);
        var ids = new LinkedHashSet<>(soFar.dividends().keySet());
        // A plan corporation a payer not typed by day paid a part to, one drawn on in a household year before, and one
        // the household drew capital or a loan's repayment from alone.
        ids.addAll(before.unknown());
        ids.addAll(carried.keySet());
        soFar.capitalReturned().forEach(c -> ids.add(c.payerId()));
        for (var r : soFar.loanRepayments()) {
            if (r.findDepositedInto().isEmpty()) {
                ids.add(r.payerId());
            }
        }
        var flows = new ArrayList<>(before.flows());
        var unknown = new HashSet<>(before.unknown());
        for (var id : ids) {
            var taxYear = taxYearOf(id, since);
            if (!simulation.lastDayOf(id, taxYear).isBefore(day)) {
                continue;
            }
            var own = new ArrayList<CorporateFlow.Scheduled>();
            var drawn = new HashMap<CorporationId, Money>();
            var dividends = new HashMap<CorporationId, Money>();
            var split = soFar.dividends().get(id);
            if (split != null) {
                for (var segment : split.segments()) {
                    if (!segment.taxYear().equals(taxYear)) {
                        continue;
                    }
                    if (!perDay(segment)) {
                        throw new IllegalStateException(id + "'s dividends to the household in its taxation year from "
                                + taxYear.start() + " to " + taxYear.end() + " aren't typed by day: its segment can't"
                                + " be frozen at its close before " + day);
                    }
                    addSegment(
                            own,
                            drawn,
                            dividends,
                            id,
                            segment,
                            soFar.dividendsByDate()
                                    .getOrDefault(id, Collections.emptySortedMap())
                                    .subMap(taxYear.start(), taxYear.end().plusDays(1)));
                }
            }
            var returned = new ArrayList<CorporateFlow.Scheduled>();
            for (var c : soFar.capitalReturned()) {
                if (c.payerId().equals(id) && taxYear.contains(c.date())) {
                    returned.add(capitalReturned(c));
                    drawn.merge(id, c.amount(), Money::plus);
                }
            }
            for (var r : soFar.loanRepayments()) {
                if (r.payerId().equals(id)
                        && taxYear.contains(r.date())
                        && r.findDepositedInto().isEmpty()) {
                    drawn.merge(id, r.amount(), Money::plus);
                }
            }
            if (unknown.remove(id)) {
                flows.addAll(own);
                flows.addAll(returned);
            }
            // A payer not typed by day: its parts to the corporation in its year, each its day's.
            for (var payer : before.unknown()) {
                var paying = soFar.dividends().get(payer);
                if (paying == null || payer.equals(id)) {
                    continue;
                }
                for (var part : paying.toOthers()) {
                    if (part.holderId().findCorporation().filter(id::equals).isPresent()
                            && taxYear.contains(part.date())) {
                        addParts(flows, part, payer, true);
                    }
                }
            }
            var frozen = YearsDraws.builder()
                    .taxYear(taxYear)
                    .drawn(drawn.getOrDefault(id, Money.ZERO))
                    .dividends(dividends.getOrDefault(id, Money.ZERO))
                    .loansRepaid(loansRepaid(id, taxYear, before.flows()))
                    .receipts(receivedIn.apply(id, taxYear))
                    .flows(own)
                    .build()
                    .after(carried.remove(id));
            simulation.receivedByPeople(id, taxYear, frozen.receipts());
            running.closedSegments.put(ClosedKey.of(id, taxYear), frozen);
        }
        return DrawnBefore.builder().flows(flows).unknown(unknown).build();
    }

    /**
     * The corporations' years closed: none of their days is asked of any more, and what was worked out for a later year
     * of theirs before the close (a day asked ahead, read from the opening before it or the last run's close) is worked
     * out again from the real close; where SCHEDULED loan repayments were decided ahead of the close, what's left
     * repayable is refreshed from the real close less what they already took (if the opening moved, the plan runs again
     * via LastRunPools.OpeningOf).
     */
    private void closedBefore(YearInProgress running, Map<CorporationId, TaxYear> closed) {
        closed.forEach((id, taxYear) -> {
            var key = ClosedKey.of(id, taxYear);
            var frozen = running.closedSegments.get(key);
            if (frozen == null && carried.containsKey(id)) {
                throw new IllegalStateException(id + "'s taxation year from " + taxYear.start()
                        + " closed without the household's segment of it frozen");
            }
            running.closedThrough.put(key, taxYear.end());
            var years = running.corporationYears.get(id);
            if (years == null) {
                return;
            }
            years.removeIf(year -> {
                if (!year.taxYear.start().isAfter(taxYear.end())) {
                    return false;
                }
                if (year.repayable != null) {
                    Money capacity = simulation.loanRepaymentCapacity(id, year.taxYear);
                    Money limit =
                            limits.find(id, year.taxYear).map(capacity::min).orElse(capacity);
                    year.repayable = limit.minus(year.scheduledRepaid).atLeastZero();
                    year.capacity = null;
                    return false;
                }
                return true;
            });
        });
    }

    /**
     * A corporation's CDA before a day's dividends below its opening, as the corporations' year run through the day
     * works it ({@link CorporateSimulation#cdaBelowOpening}), the household's draws before the day as booked so far;
     * none before the household's first day, past it, or where its draws before it can't be known before the year ends.
     */
    private @Nullable Money cdaBelowOpening(YearInProgress running, CorporationId id, LocalDate day, Money paid) {
        if (drawnSoFar == null || running.today == null || !day.equals(running.today)) {
            simulation.unquoted(id, day);
            return null;
        }
        if (!day.equals(running.quotedOn)) {
            running.quotedOn = day;
            running.quotes.clear();
            running.before = drawnBefore(day);
        }
        var before = requireNonNull(running.before);
        if (before.unknown().contains(id)) {
            simulation.unquoted(id, day);
            return null;
        }
        var quotes = running.quotes.computeIfAbsent(id, _ -> new HashMap<>());
        if (quotes.containsKey(paid)) {
            return quotes.get(paid);
        }
        var below = simulation.cdaBelowOpening(id, day, before.flows(), paid);
        quotes.put(paid, below);
        return below;
    }

    /** The CDA's tranches reading their room on the day. */
    private static List<DividendCapacity.Tranche> withRoom(List<DividendCapacity.Tranche> tranches, CdaRoom room) {
        return tranches.stream()
                .map(t -> t.type() == DividendType.CAPITAL ? t.withRoom(room) : t)
                .toList();
    }

    List<CorporateSimulation.DividendToPerson> dividendsToPeople(Year year) {
        return simulation.dividendsToPeople(running(year).year);
    }

    List<CorporateFlow.Scheduled> dividendsToTrusts(Year year) {
        return simulation.dividendsToTrusts(running(year).year);
    }

    void paidToPeople(List<CorporateFlow.Scheduled> dividends) {
        inProgress().decidedFlows.addAll(dividends);
    }

    private Optional<HouseholdFlow.Scheduled> call(
            YearInProgress running, ShareholderLoans.Call c, Map<AccountId, Map<TaxYear, Money>> paidInTaxYear) {
        var taxYear = taxYearOf(c.corporationId(), c.date());
        Money paidInSameTaxYear =
                paidInTaxYear.getOrDefault(c.loanAccountId(), Map.of()).getOrDefault(taxYear, Money.ZERO);
        Money owed = owedAsTheYearStarted(running, c).minus(paidInSameTaxYear);
        unpaid.remove(c.loanAccountId());
        if (!owed.isPositive()) {
            return Optional.empty();
        }
        running.called.put(c.loanAccountId(), owed);
        return Optional.of(HouseholdFlow.LoanRepayment.builder()
                .date(c.date())
                .amount(owed)
                .payerId(c.corporationId())
                .loanAccountId(c.loanAccountId())
                .shareholderId(c.shareholderId())
                .toAccountId(c.to())
                .origin(FlowOrigin.MANDATORY)
                .build());
    }

    /**
     * What a loan called at a death owed as the household's year started. A corporation whose taxation year is the
     * household's: its ledger, as its last close left it. One whose year ends on another day: its ledger as the
     * taxation year holding the death began, less what the household's year before repaid on it in that year's days;
     * a death after the year end within the household's year isn't known as it starts (the close between posts the
     * year's credits), and throws (the simulation's, naming M8).
     */
    private Money owedAsTheYearStarted(YearInProgress running, ShareholderLoans.Call c) {
        var taxYear = taxYearOf(c.corporationId(), c.date());
        if (isCalendarYear(taxYear, running.year)) {
            return simulation.loanOwed(c.loanAccountId(), running.year);
        }
        Money owed = simulation.loanOwed(c.loanAccountId(), taxYear);
        var earlier = carried.get(c.corporationId());
        return earlier != null && earlier.taxYear().equals(taxYear)
                ? owed.minus(earlier.loansRepaid().getOrDefault(c.loanAccountId(), Money.ZERO))
                : owed;
    }

    private YearInProgress inProgress() {
        if (current == null) {
            throw new IllegalStateException("No year has started");
        }
        return current;
    }

    /** The year running, which holds the day. */
    private YearInProgress running(LocalDate day) {
        var running = inProgress();
        if (running.year.getValue() != day.getYear()) {
            throw new IllegalStateException(
                    "A day of " + day.getYear() + " asked while " + running.year + " is running");
        }
        return running;
    }

    private YearInProgress running(Year year) {
        var running = inProgress();
        if (!running.year.equals(year)) {
            throw new IllegalStateException("Year " + year + " asked while " + running.year + " is running");
        }
        return running;
    }

    /**
     * The corporations' flows of the year with the household's draws as {@code paid}, {@code dividendsByDate} and
     * {@code loanRepayments} give them (the year's whole, or so far: {@link #drawnBefore}): the year's base and decided
     * flows, each loan repayment on its day, each corporation's dividends by type on the days they were typed, and the
     * other holders' parts; with what the household drew on each corporation and what was repaid at a death.
     */
    private Assembled assemble(
            YearInProgress running,
            Map<CorporationId, DividendSplit> paid,
            Map<CorporationId, SortedMap<LocalDate, Money>> dividendsByDate,
            List<HouseholdFlow.LoanRepayment> loanRepayments,
            List<HouseholdFlow.CorporateCapitalReturned> capitalReturned,
            boolean openOnly) {
        var year = running.year;
        // The year's end leaves out what a taxation year closed within it drew: its close took it (freezeClosing).
        boolean closedOut = openOnly && !running.closedSegments.isEmpty();
        var flows = new ArrayList<>(baseFlows.getOrDefault(year, List.of()));
        flows.addAll(running.decidedFlows);
        var repaidAtDeath = new HashMap<AccountId, Money>();
        // What the household drew on each corporation: its dividends, PUC returned on redemptions, and the loan
        // repayments it drew (not a death's call).
        var drawn = new HashMap<CorporationId, Money>();
        var dividends = new HashMap<CorporationId, Money>();
        for (var c : capitalReturned) {
            if (closedOut && closedIn(running, c.payerId(), c.date())) {
                continue;
            }
            flows.add(capitalReturned(c));
            drawn.merge(c.payerId(), c.amount(), Money::plus);
        }
        for (var r : loanRepayments) {
            if (closedOut && closedIn(running, r.payerId(), r.date())) {
                continue;
            }
            // The corporation repays it that day.
            flows.add(CorporateFlow.LoanRepayment.builder()
                    .date(r.date())
                    .amount(r.amount())
                    .corporationId(r.payerId())
                    .loanAccountId(r.loanAccountId())
                    .build());
            if (r.findDepositedInto().isPresent()) {
                repaidAtDeath.merge(r.loanAccountId(), r.amount(), Money::plus);
            } else {
                drawn.merge(r.payerId(), r.amount(), Money::plus);
            }
        }
        paid.forEach((id, split) -> {
            var byDate = dividendsByDate.get(id);
            for (var segment : split.segments()) {
                if (closedOut && closedIn(running, id, segment.taxYear().start())) {
                    continue;
                }
                addSegment(
                        flows,
                        drawn,
                        dividends,
                        id,
                        segment,
                        byDate == null
                                ? new TreeMap<>(Map.of(
                                        lastDayIn(segment, year),
                                        segment.dividends().total()))
                                : within(split, segment, byDate));
            }
        });
        return Assembled.builder()
                .flows(flows)
                .repaidAtDeath(repaidAtDeath)
                .drawn(drawn)
                .dividends(dividends)
                .build();
    }

    /** Whether the day is of a taxation year of the corporation's closed within the household's year. */
    private static boolean closedIn(YearInProgress running, CorporationId id, LocalDate day) {
        for (var key : running.closedSegments.keySet()) {
            if (key.corporationId().equals(id) && !day.isAfter(key.taxYear().end())) {
                return true;
            }
        }
        return false;
    }

    private static CorporateFlow.CapitalReturned capitalReturned(HouseholdFlow.CorporateCapitalReturned c) {
        return CorporateFlow.CapitalReturned.builder()
                .date(c.date())
                .amount(c.amount())
                .corporationId(c.payerId())
                .holderId(c.recipientId())
                .origin(FlowOrigin.STRATEGY)
                .statedCapitalRemoved(c.statedCapitalRemoved())
                .build();
    }

    /**
     * One segment of a corporation's dividends to the household, on the days it holds ({@code dates}: each day's
     * dividends): its capital dividends on the days they were typed, each no more than the CDA then, the taxable ones
     * over the rest of each day's; each type over the days it was typed on (the part designated eligible and elected
     * non-eligible over the eligible's days, marked so: s. 185.1(2)); and the other holders' parts of the classes they
     * were declared on, a trust's and a plan corporation's received by them, a dependant's leaving the plan.
     */
    private void addSegment(
            List<CorporateFlow.Scheduled> flows,
            Map<CorporationId, Money> drawn,
            Map<CorporationId, Money> dividends,
            CorporationId id,
            DividendSplit.Segment segment,
            SortedMap<LocalDate, Money> dates) {
        var paid = segment.dividends();
        drawn.merge(id, paid.total(), Money::plus);
        dividends.merge(id, paid.total(), Money::plus);
        var capital = segment.capitalByDate();
        var rest = dates;
        if (!capital.isEmpty() && Money.sum(capital.values()).equals(paid.capital())) {
            capital.forEach((day, amount) -> flows.add(dividend(day, amount, id, DividendType.CAPITAL)));
            var less = new TreeMap<>(dates);
            capital.forEach((day, amount) -> less.merge(day, amount.negate(), Money::plus));
            less.values().removeIf(amount -> !amount.isPositive());
            rest = less;
        } else {
            add(flows, dates, id, DividendType.CAPITAL, paid.capital(), false);
        }
        var eligibleDays = ofType(segment, DividendType.ELIGIBLE, rest);
        add(flows, eligibleDays, id, DividendType.ELIGIBLE, paid.eligible(), false);
        Money elected = segment.elected().min(paid.nonEligible());
        add(
                flows,
                ofType(segment, DividendType.NON_ELIGIBLE, rest),
                id,
                DividendType.NON_ELIGIBLE,
                paid.nonEligible().minus(elected),
                false);
        add(flows, eligibleDays, id, DividendType.NON_ELIGIBLE, elected, true);
        for (var part : segment.toOthers()) {
            Money declared = addParts(flows, part, id, false);
            drawn.merge(id, declared, Money::plus);
            dividends.merge(id, declared, Money::plus);
        }
    }

    /**
     * An other holder's part of a day's dividends, each type on its day (the elected non-eligible marked so), received
     * by the holder (a trust or a plan corporation) or leaving the plan (a dependant); {@code toCorporation}: only
     * where the holder is a plan corporation. Returns what it declared.
     */
    private Money addParts(
            List<CorporateFlow.Scheduled> flows, DividendSplit.ToHolder part, CorporationId id, boolean toCorporation) {
        var holder = part.holderId();
        boolean received = holder.findTrust().isPresent()
                || holder.findCorporation().filter(statedCapital::containsKey).isPresent();
        if (toCorporation && !received) {
            return Money.ZERO;
        }
        var spec = PartSpec.builder().part(part).payerId(id).received(received).build();
        var parts = part.dividends();
        Money partElected = part.elected().min(parts.nonEligible());
        Money declared = Money.ZERO;
        for (var type : DividendType.values()) {
            Money amount =
                    type == DividendType.NON_ELIGIBLE ? parts.nonEligible().minus(partElected) : parts.amountOf(type);
            addPart(flows, spec, type, amount, false);
            if (type == DividendType.NON_ELIGIBLE) {
                addPart(flows, spec, type, partElected, true);
            }
            declared = declared.plus(amount.atLeastZero());
        }
        return declared.plus(partElected);
    }

    /** The segment's last day in the household's year: its year end, or December 31 where its year ends after. */
    private static LocalDate lastDayIn(DividendSplit.Segment segment, Year year) {
        var lastDay = Years.lastDay(year);
        return segment.taxYear().end().isAfter(lastDay)
                ? lastDay
                : segment.taxYear().end();
    }

    /** The days the segment holds: all of them where the split is its one segment. */
    private static <V> SortedMap<LocalDate, V> within(
            DividendSplit split, DividendSplit.Segment segment, SortedMap<LocalDate, V> days) {
        if (split.segments().size() == 1) {
            return days;
        }
        return between(days, segment.taxYear().start(), segment.taxYear().end().plusDays(1));
    }

    /**
     * The days from {@code from} and before {@code to}, read at once: {@code days} may be a view of a narrower range
     * (drawnUpTo's days before the day), whose own subMap throws for a bound outside it, so the bounds are its own
     * days' where they reach past them; {@code days} itself where it holds no day outside them.
     */
    private static <V> SortedMap<LocalDate, V> between(SortedMap<LocalDate, V> days, LocalDate from, LocalDate to) {
        if (days.isEmpty()) {
            return days;
        }
        var first = days.firstKey();
        var last = days.lastKey();
        boolean fromFirst = !from.isAfter(first);
        if (to.isAfter(last)) {
            if (fromFirst) {
                return days;
            }
            return from.isAfter(last) ? Collections.emptySortedMap() : days.tailMap(from);
        }
        if (!to.isAfter(first)) {
            return Collections.emptySortedMap();
        }
        return fromFirst ? days.headMap(to) : from.isBefore(to) ? days.subMap(from, to) : Collections.emptySortedMap();
    }

    /**
     * The year's flows as assembled, what the household drew on each corporation (dividends and the loan repayments it
     * drew), its dividends alone, and the loans repaid at a death.
     */
    @Builder
    private record Assembled(
            List<CorporateFlow.Scheduled> flows,
            Map<AccountId, Money> repaidAtDeath,
            Map<CorporationId, Money> drawn,
            Map<CorporationId, Money> dividends) {
        Assembled {
            flows = List.copyOf(flows);
            repaidAtDeath = Maps.copyOf(repaidAtDeath);
            drawn = Maps.copyOf(drawn);
            dividends = Maps.copyOf(dividends);
        }
    }

    /**
     * The year's flows dated before {@code day}, the household's draws on the days before it as booked so far, and what
     * the trusts paid the plan's corporations of them and of their receipts known as the year opened (fromTrusts):
     * those a run of the corporations' year through the day before it applies; but a corporation's whose dividends of
     * the year aren't their days' ({@link #perDay}: the year's end shares them among the days otherwise, so they're
     * known only then), and the plan corporations its class dividends pay a part to, directly or through a trust, which
     * are {@code unknown}.
     */
    DrawnBefore drawnBefore(LocalDate day) {
        return drawnUpTo(day, true);
    }

    /**
     * Live net asset value of {@code corporationId} on {@code day} after accrued earnings/growth and all already-booked
     * draws through {@code day}, or {@code null} when the year isn't opened with draws yet.
     */
    @Nullable
    Money netAssetsOn(CorporationId corporationId, LocalDate day) {
        var running = current;
        if (running == null || drawnSoFar == null || !running.year.equals(Year.from(day))) {
            return null;
        }
        var through = drawnUpTo(day.plusDays(1), false);
        return simulation.netAssetsOn(corporationId, day, through.flows());
    }

    private DrawnBefore drawnUpTo(LocalDate beforeDay, boolean requirePerDay) {
        var soFar = requireNonNull(drawnSoFar, "No household's draws are known").get();
        var paid = new LinkedHashMap<CorporationId, DividendSplit>();
        var unknown = new HashSet<CorporationId>();
        for (var entry : soFar.dividends().entrySet()) {
            var split = entry.getValue();
            if (perDay(split)) {
                paid.put(entry.getKey(), before(split, beforeDay, Years.lastDay(inProgress().year)));
                continue;
            }
            if (!requirePerDay) {
                paid.put(
                        entry.getKey(),
                        cashDividendsBefore(
                                split,
                                beforeDay,
                                soFar.dividendsByDate().getOrDefault(entry.getKey(), Collections.emptySortedMap())));
                continue;
            }
            unknown.add(entry.getKey());
            split.toOthers().forEach(part -> {
                part.holderId()
                        .findCorporation()
                        .filter(statedCapital::containsKey)
                        .ifPresent(unknown::add);
                if (part.holderId().findTrust().isPresent()) {
                    unknown.addAll(trustPayouts.reachedFrom(entry.getKey()));
                }
            });
        }
        paid.keySet().removeAll(unknown);
        var byDate = new LinkedHashMap<CorporationId, SortedMap<LocalDate, Money>>();
        soFar.dividendsByDate().forEach((id, days) -> {
            if (!unknown.contains(id)) {
                byDate.put(id, days.headMap(beforeDay));
            }
        });
        var rawRepayments = soFar.loanRepayments();
        var repayments = rawRepayments.isEmpty()
                ? rawRepayments
                : rawRepayments.stream()
                        .filter(r -> r.date().isBefore(beforeDay))
                        .toList();
        var rawReturned = soFar.capitalReturned();
        var returned = rawReturned.isEmpty()
                ? rawReturned
                : rawReturned.stream()
                        .filter(c -> c.date().isBefore(beforeDay) && !unknown.contains(c.payerId()))
                        .toList();
        var flows =
                new ArrayList<CorporateFlow.Scheduled>(assemble(inProgress(), paid, byDate, repayments, returned, false)
                        .flows());
        flows.addAll(fromTrusts(paid, beforeDay));
        flows.removeIf(f -> !f.date().isBefore(beforeDay));
        return DrawnBefore.builder().flows(flows).unknown(unknown).build();
    }

    /**
     * What the trusts paid the plan's corporations before the day, as their T3s decide it: of their receipts known as
     * the year opened and the parts of the household's draws paid them before it (each split's to a trust), each payout
     * the beneficiary's flows on its day (CorporateFlow.FromTrust.of), as the rounds' step books them at the year's end
     * (the owner's decision 2: a beneficiary's quotes on the cash it has received).
     */
    private List<CorporateFlow.FromTrust> fromTrusts(Map<CorporationId, DividendSplit> paid, LocalDate beforeDay) {
        if (!trustPayouts.paysAny()) {
            return List.of();
        }
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        paid.forEach((payerId, split) -> split.toOthers().stream()
                .filter(part -> part.date().isBefore(beforeDay))
                .forEach(part -> part.holderId().findTrust().ifPresent(trustId -> {
                    for (var type : DividendType.values()) {
                        var key = TrustReceipt.builder()
                                .trustId(trustId)
                                .payerId(payerId)
                                .date(part.date())
                                .type(type)
                                .amount(Money.ZERO)
                                .build();
                        amounts.merge(key, part.dividends().amountOf(type), Money::plus);
                    }
                })));
        var funding = new ArrayList<TrustReceipt>();
        amounts.forEach((key, amount) -> {
            if (amount.isPositive()) {
                funding.add(key.toBuilder().amount(amount).build());
            }
        });
        return trustPayouts.paidThrough(beforeDay.minusDays(1), funding).stream()
                .filter(p -> p.date().isBefore(beforeDay))
                .flatMap(p -> CorporateFlow.FromTrust.of(p).stream())
                .toList();
    }

    /**
     * The household's cash dividends from the corporation before the day, each segment's on its own days, as
     * non-eligible: for a payer whose types are known only at the year's end, the net assets a day reads.
     */
    private static DividendSplit cashDividendsBefore(
            DividendSplit split, LocalDate beforeDay, SortedMap<LocalDate, Money> byDate) {
        var segments = new ArrayList<DividendSplit.Segment>(split.segments().size());
        for (var segment : split.segments()) {
            var dated = between(within(split, segment, byDate), LocalDate.MIN, beforeDay);
            var types = new TreeMap<LocalDate, Dividends>();
            dated.forEach((d, amount) -> types.put(d, Dividends.of(DividendType.NON_ELIGIBLE, amount)));
            segments.add(segment.toBuilder()
                    .dividends(Dividends.of(DividendType.NON_ELIGIBLE, Money.sum(dated.values())))
                    .elected(Money.ZERO)
                    .typesByDate(types)
                    .capitalByDate(Collections.emptySortedMap())
                    .toOthers(electedNone(segment.toOthers(), beforeDay))
                    .build());
        }
        return withSegments(split, segments);
    }

    /** The parts paid before the day, with none of the year's election (its end's). */
    private static List<DividendSplit.ToHolder> electedNone(List<DividendSplit.ToHolder> parts, LocalDate beforeDay) {
        return parts.stream()
                .filter(part -> part.date().isBefore(beforeDay))
                .map(part -> part.toBuilder().elected(Money.ZERO).build())
                .toList();
    }

    /** The split with these segments, its calendar dividends theirs added up. */
    private static DividendSplit withSegments(DividendSplit split, List<DividendSplit.Segment> segments) {
        var dividends = segments.getFirst().dividends();
        for (int i = 1; i < segments.size(); i++) {
            dividends = dividends.plus(segments.get(i).dividends());
        }
        return split.toBuilder().dividends(dividends).segments(segments).build();
    }

    /**
     * The year's flows before a day, as {@link #drawnBefore} gives them, and the corporations whose flows of those days
     * aren't known before the year ends.
     */
    @Builder
    record DrawnBefore(List<CorporateFlow.Scheduled> flows, Set<CorporationId> unknown) {
        DrawnBefore {
            flows = List.copyOf(flows);
            unknown = Set.copyOf(unknown);
        }
    }

    /**
     * Whether a corporation's dividends of the year are their days' as typed, so that every day's flows are its own
     * whatever the year's later days bring: each segment's types, as typed before its election under s. 185.1(2) (which
     * its year's end shares among its eligible days), the sum of its days' (the capital ones as well).
     */
    private static boolean perDay(DividendSplit split) {
        for (var segment : split.segments()) {
            if (!perDay(segment)) {
                return false;
            }
        }
        return true;
    }

    private static boolean perDay(DividendSplit.Segment segment) {
        if (segment.dividends().total().isZero()
                && segment.elected().isZero()
                && segment.typesByDate().isEmpty()
                && segment.capitalByDate().isEmpty()) {
            return true;
        }
        var typed = Dividends.NONE;
        for (var types : segment.typesByDate().values()) {
            typed = typed.plus(types);
        }
        var elected = segment.elected();
        var beforeElection = segment.dividends().toBuilder()
                .eligible(segment.dividends().eligible().plus(elected))
                .nonEligible(segment.dividends().nonEligible().minus(elected))
                .build();
        return typed.equals(beforeElection)
                && Money.sum(segment.capitalByDate().values())
                        .equals(segment.dividends().capital());
    }

    /**
     * A corporation's dividends of the days before {@code day}, of a split whose segments are their days'
     * ({@link #perDay}), as each day typed them: a segment's election under s. 185.1(2) is its year end's, and a day's
     * CDA reads none of it (only its capital dividends and its cash); a segment of a taxation year ended before the day
     * and before the household's last day ({@code lastDay}: one closed or closing within its year), as it stands, its
     * election with it (as its close takes it: freezeClosing). A year ending on the household's last day is always cut
     * at the day, its election none, as when every year ends December 31 (a day after it: netAssetsOn December 31).
     */
    private static DividendSplit before(DividendSplit split, LocalDate day, LocalDate lastDay) {
        if (split.dividends().total().isZero() && split.toOthers().isEmpty()) {
            return split;
        }
        var segments = new ArrayList<DividendSplit.Segment>(split.segments().size());
        for (var segment : split.segments()) {
            var end = segment.taxYear().end();
            if ((end.isBefore(day) && end.isBefore(lastDay))
                    || (segment.dividends().total().isZero()
                            && segment.elected().isZero()
                            && segment.typesByDate().isEmpty()
                            && segment.capitalByDate().isEmpty()
                            && segment.toOthers().isEmpty())) {
                segments.add(segment);
                continue;
            }
            var types = segment.typesByDate().headMap(day);
            var dividends = Dividends.NONE;
            for (var t : types.values()) {
                dividends = dividends.plus(t);
            }
            segments.add(segment.toBuilder()
                    .dividends(dividends)
                    .elected(Money.ZERO)
                    .typesByDate(types)
                    .capitalByDate(segment.capitalByDate().headMap(day))
                    .toOthers(electedNone(segment.toOthers(), day))
                    .build());
        }
        return withSegments(split, segments);
    }

    /** The household's draws on the corporations so far, as its year books them. */
    void drawnSoFar(Supplier<AccountSimulation.Drawn> drawnSoFar) {
        this.drawnSoFar = drawnSoFar;
    }

    /** Each taxpayer's dividends from a corporation in its taxation year so far (AccountSimulation.receivedIn). */
    void receivedIn(BiFunction<CorporationId, TaxYear, List<DividendReceived>> receivedIn) {
        this.receivedIn = receivedIn;
    }

    /**
     * Runs the corporations' year once the household's is done: each corporation's dividends to the household by type
     * (paid), dated by the year's (dividendsByDate); the loan repayments the funding order drew or a death called;
     * loansNotRepaid: what those asked beyond what their corporations could repay, by day. Returns what of the
     * household's capital dividends the corporations' years paid taxable instead, by corporation
     * (CorporationsYear.retyped).
     */
    Map<CorporationId, List<Retyped>> yearEnded(
            Year year,
            Map<CorporationId, DividendSplit> paid,
            Map<CorporationId, SortedMap<LocalDate, Money>> dividendsByDate,
            List<HouseholdFlow.LoanRepayment> loanRepayments,
            List<HouseholdFlow.CorporateCapitalReturned> capitalReturned,
            Map<AccountId, NavigableMap<LocalDate, Money>> loansNotRepaid) {
        var running = running(year);
        var assembled = assemble(running, paid, dividendsByDate, loanRepayments, capitalReturned, true);
        var flows = assembled.flows();
        var repaidAtDeath = assembled.repaidAtDeath();
        var drawn = assembled.drawn();
        var dividends = assembled.dividends();
        // What a death couldn't repay is due on a SCHEDULED loan's next date.
        running.called.forEach(
                (id, owed) -> unpaid.merge(id, owed.minus(repaidAtDeath.getOrDefault(id, Money.ZERO)), Money::plus));
        // Each close takes its taxation year's days': a SCHEDULED date and the death after it ask for the same balance
        // (LoansNotRepaid.in).
        loansNotRepaid.forEach((loan, byDate) ->
                askedNotRepaid.computeIfAbsent(loan, _ -> new TreeMap<>()).putAll(byDate));
        var notRepaid = LoansNotRepaid.builder()
                .scheduled(scheduledNotRepaid)
                .asked(askedNotRepaid)
                .build();
        if (inCalendarYears(running, paid, drawn, loanRepayments)) {
            simulation.receivedByPeople(
                    year,
                    paid.values().stream()
                            .flatMap(split -> split.receipts().stream())
                            .toList());
            var stepped = simulation.yearEnded(year, flows, notRepaid);
            years.add(stepped);
            drawn.forEach((id, amount) ->
                    drewShort(stepped, id, endingIn(id, year), amount, dividends.getOrDefault(id, Money.ZERO)));
            return retypedOfTheHousehold(stepped);
        }
        checkFrozen(running, paid, dividendsByDate);
        var open = openDraws(running, paid, drawn, dividends, flows);
        open.forEach((id, draws) -> {
            if (!draws.taxYear().end().isAfter(Years.lastDay(year))) {
                simulation.receivedByPeople(id, draws.taxYear(), draws.receipts());
            }
        });
        var stepped = simulation.yearEnded(year, flows, notRepaid);
        years.add(stepped);
        running.closedSegments.forEach((key, closed) ->
                drewShort(stepped, key.corporationId(), closed.taxYear(), closed.drawn(), closed.dividends()));
        open.forEach((id, draws) -> {
            if (draws.taxYear().end().isAfter(Years.lastDay(year))) {
                carried.put(id, draws.toBuilder().flows(List.of()).build());
            } else {
                drewShort(stepped, id, draws.taxYear(), draws.drawn(), draws.dividends());
            }
        });
        return retypedOfTheHousehold(stepped);
    }

    /**
     * Whether every corporation's draws of the household's year are of its taxation year ending on its last day, none
     * closed within it nor carried from the year before: the year's receipts and shortfalls are the calendar year's. A
     * corporation drawn on by capital returned or a loan's repayment alone counts where its year isn't the calendar
     * year, and so does one whose loans were repaid on a SCHEDULED date or called at a death alone (what its year open
     * past December 31 repaid is carried to the next household year: loanRepayable); those are asked of the years
     * already found (taxYearOf: the date's repayable amount was asked as the year started), no call more.
     */
    private boolean inCalendarYears(
            YearInProgress running,
            Map<CorporationId, DividendSplit> paid,
            Map<CorporationId, Money> drawn,
            List<HouseholdFlow.LoanRepayment> loanRepayments) {
        if (!running.closedSegments.isEmpty() || !carried.isEmpty()) {
            return false;
        }
        var lastDay = Years.lastDay(running.year);
        for (var f : running.decidedFlows) {
            if (f instanceof CorporateFlow.LoanRepayment r
                    && !isCalendarYear(taxYearOf(r.corporationId(), lastDay), running.year)) {
                return false;
            }
        }
        for (var r : loanRepayments) {
            if (r.findDepositedInto().isPresent() && !isCalendarYear(taxYearOf(r.payerId(), lastDay), running.year)) {
                return false;
            }
        }
        for (var id : drawn.keySet()) {
            if (!isCalendarYear(simulation.taxYearOf(id, lastDay), running.year)) {
                return false;
            }
        }
        for (var split : paid.values()) {
            for (var segment : split.segments()) {
                if (!segment.taxYear().end().equals(lastDay)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isCalendarYear(TaxYear taxYear, Year year) {
        return taxYear.end().equals(Years.lastDay(year)) && taxYear.start().equals(year.atDay(1));
    }

    /**
     * Each corporation's taxation year open at the household's year end, or closing on its last day, and what the
     * household drew on it in its days ({@code drawn}, {@code dividends}: the year's end assembled them, none of a
     * year closed within it), with its taxpayers' receipts in them, what it repaid on its loans in them (among
     * {@code flows}, the year's as assembled) and what an earlier household year drew in it.
     */
    private Map<CorporationId, YearsDraws> openDraws(
            YearInProgress running,
            Map<CorporationId, DividendSplit> paid,
            Map<CorporationId, Money> drawn,
            Map<CorporationId, Money> dividends,
            List<CorporateFlow.Scheduled> flows) {
        var ids = new LinkedHashSet<>(paid.keySet());
        ids.addAll(drawn.keySet());
        ids.addAll(carried.keySet());
        for (var f : flows) {
            if (f instanceof CorporateFlow.LoanRepayment r) {
                ids.add(r.corporationId());
            }
        }
        var open = new LinkedHashMap<CorporationId, YearsDraws>();
        for (var id : ids) {
            var split = paid.get(id);
            TaxYear taxYear = null;
            if (split != null) {
                for (var segment : split.segments()) {
                    if (!closedIn(running, id, segment.taxYear().start())) {
                        taxYear = segment.taxYear();
                    }
                }
            }
            if (taxYear == null) {
                taxYear = taxYearOf(id, Years.lastDay(running.year));
            }
            var year = taxYear;
            var receipts = split == null
                    ? List.<DividendReceived>of()
                    : split.receipts().stream()
                            .filter(r -> year.contains(r.date()))
                            .toList();
            var draws = YearsDraws.builder()
                    .taxYear(taxYear)
                    .drawn(drawn.getOrDefault(id, Money.ZERO))
                    .dividends(dividends.getOrDefault(id, Money.ZERO))
                    .loansRepaid(loansRepaid(id, taxYear, flows))
                    .receipts(receipts)
                    .flows(List.of())
                    .build();
            var earlier = carried.remove(id);
            open.put(id, earlier != null && earlier.taxYear().equals(taxYear) ? draws.after(earlier) : draws);
            if (earlier != null && !earlier.taxYear().equals(taxYear)) {
                throw new IllegalStateException(
                        id + "'s taxation year from " + earlier.taxYear().start()
                                + ", open at the household's last year end, neither closed nor open at this one's");
            }
        }
        return open;
    }

    /** What the corporation repaid on each of its loans on the taxation year's days, among the flows. */
    private static Map<AccountId, Money> loansRepaid(
            CorporationId id, TaxYear taxYear, List<CorporateFlow.Scheduled> flows) {
        var repaid = new HashMap<AccountId, Money>();
        for (var f : flows) {
            if (f instanceof CorporateFlow.LoanRepayment r
                    && r.corporationId().equals(id)
                    && taxYear.contains(r.date())) {
                repaid.merge(r.loanAccountId(), r.amount(), Money::plus);
            }
        }
        return repaid;
    }

    /**
     * Each segment frozen at its close is as it was closed: worked out of its own days, nothing the household's later
     * days booked moved it (DividendLedger.inSegments). Throws otherwise, naming it.
     */
    private void checkFrozen(
            YearInProgress running,
            Map<CorporationId, DividendSplit> paid,
            Map<CorporationId, SortedMap<LocalDate, Money>> dividendsByDate) {
        running.closedSegments.forEach((key, closed) -> {
            var id = key.corporationId();
            var split = paid.get(id);
            if (split == null) {
                return;
            }
            for (var segment : split.segments()) {
                if (!segment.taxYear().equals(closed.taxYear())) {
                    continue;
                }
                var flows = new ArrayList<CorporateFlow.Scheduled>();
                addSegment(
                        flows,
                        new HashMap<>(),
                        new HashMap<>(),
                        id,
                        segment,
                        dividendsByDate
                                .getOrDefault(id, Collections.emptySortedMap())
                                .subMap(
                                        segment.taxYear().start(),
                                        segment.taxYear().end().plusDays(1)));
                if (!flows.equals(closed.flows())) {
                    throw new IllegalStateException(id + "'s dividends to the household in its taxation year from "
                            + segment.taxYear().start() + " to "
                            + segment.taxYear().end()
                            + " moved after its close: " + closed.flows() + " closed, " + flows + " now");
                }
            }
        });
    }

    /**
     * What the household drew on the corporation in its taxation year ({@code amount}), short during it or, of its
     * dividends, as far as it owes more than it holds at its end (the solvency test, which a loan's repayment isn't
     * held to): the next run's limit on it (DrawLimits).
     */
    private void drewShort(CorporationsYear stepped, CorporationId id, TaxYear taxYear, Money amount, Money dividends) {
        var closed = rowFor(stepped.getCorporation(id), taxYear);
        var closedDebts = closed.debts();
        Money revolvingDebt = closedDebts == null
                ? Money.ZERO
                : closedDebts.values().stream().map(DebtYear::closingBalance).collect(Money.summing());
        Money realizableNetAssets =
                closed.netAssets().minus(revolvingDebt).plus(simulation.realPropertyLessStaticDebt(id, taxYear.end()));
        Money insolvent = realizableNetAssets
                .negate()
                .plus(simulation.dividendSolvencyStatedCapitalFloor(id, Year.from(taxYear.end())));
        Money shortfall = closed.shortfall().max(insolvent.min(dividends));
        if (amount.isPositive() && shortfall.isPositive()) {
            limits.drewShort(id, taxYear, amount, shortfall);
        }
    }

    private static CorporateYear rowFor(CorporateYear row, TaxYear taxYear) {
        for (var cur = row; cur != null; cur = cur.earlierYear()) {
            if (taxYear.equals(cur.taxYear())) {
                return cur;
            }
        }
        return row;
    }

    /**
     * What of the household's capital dividends the corporations' years paid taxable instead, by corporation: a trust's
     * part retyped is income the trust kept, its payouts decided on the day as received standing
     * (TrustPayouts.asDecided), so nothing of the household's moves with it. A part may be dated before the household's
     * year (a taxation year ending on another day than December 31, begun in the year before and closed in this one):
     * the household retypes it in the year before's books and reassesses that year's returns
     * (CorporateRun.InStep.endYear, RetypedByYear). Every part is one of the plan's own draws (OpenCorporateYear
     * retypes the drawn capital dividends alone), so none is dated before the plan's start.
     */
    private static Map<CorporationId, List<Retyped>> retypedOfTheHousehold(CorporationsYear stepped) {
        // The year stays the one asked of until the next starts: the household's rework at its end reads its
        // capacities.
        var household = new LinkedHashMap<CorporationId, List<Retyped>>();
        stepped.retyped().forEach((id, parts) -> {
            var theirs = parts.stream()
                    .filter(part -> part.holderId() == null
                            || part.holderId().findTrust().isEmpty())
                    .toList();
            if (!theirs.isEmpty()) {
                household.put(id, theirs);
            }
        });
        return household;
    }

    @Builder(toBuilder = true)
    private record PartSpec(DividendSplit.ToHolder part, CorporationId payerId, boolean received) {

        PartSpec {
            requireNonNull(part);
            requireNonNull(payerId);
        }
    }

    /**
     * One other holder's part of one type, on the day it was declared: received by the holder (a trust or a plan
     * corporation) or leaving the plan (a dependant).
     */
    private static void addPart(
            List<CorporateFlow.Scheduled> flows, PartSpec spec, DividendType type, Money amount, boolean elected) {
        if (amount.isPositive()) {
            var part = spec.part();
            PartyId holder = part.holderId();
            boolean received = spec.received();
            flows.add(dividend(part.date(), amount, spec.payerId(), type).toBuilder()
                    .recipientId(received ? holder : null)
                    .holderId(received ? null : holder)
                    .shareClassId(part.shareClassId())
                    .elected(elected)
                    .build());
        }
    }

    /**
     * The days the segment's dividends of the type were paid on, each with what was typed of it that day (typesByDate);
     * where none was, the days' dividends.
     */
    private static SortedMap<LocalDate, Money> ofType(
            DividendSplit.Segment segment, DividendType type, SortedMap<LocalDate, Money> days) {
        var byDate = new TreeMap<LocalDate, Money>();
        segment.typesByDate().forEach((day, types) -> {
            Money amount = types.amountOf(type);
            if (amount.isPositive()) {
                byDate.put(day, amount);
            }
        });
        return byDate.isEmpty() ? days : byDate;
    }

    /**
     * The year's dividends of one type, shared among the days by what's given each day, each day's to the cent, rounded
     * as the days add up (Money.sharedAtTheCent).
     */
    private static void add(
            List<CorporateFlow.Scheduled> flows,
            SortedMap<LocalDate, Money> byDate,
            CorporationId payerId,
            DividendType type,
            Money amount,
            boolean elected) {
        if (!amount.isPositive()) {
            return;
        }
        var weights = new LinkedHashMap<LocalDate, WorkingMoney>();
        byDate.forEach((day, paid) -> weights.put(day, paid.toWorking()));
        for (var day : amount.sharedAtTheCentByFigures(weights).entrySet()) {
            Money share = day.getValue();
            if (share.isPositive()) {
                flows.add(dividend(day.getKey(), share, payerId, type).toBuilder()
                        .elected(elected)
                        .build());
            }
        }
    }

    private static CorporateFlow.Dividend dividend(
            LocalDate date, Money amount, CorporationId payerId, DividendType type) {
        return CorporateFlow.Dividend.builder()
                .date(date)
                .amount(amount)
                .corporationId(payerId)
                .type(type)
                .origin(FlowOrigin.STRATEGY)
                .build();
    }

    WindUpLosses windUpLosses() {
        return simulation;
    }

    List<CorporationsYear> years() {
        return Collections.unmodifiableList(years);
    }

    List<CorporationsYear> yearsAsTheyStandNow() {
        return simulation.years();
    }

    @Nullable
    Snapshot snapshot() {
        if (!carried.isEmpty()) {
            return null;
        }
        var sim = simulation.snapshot();
        if (sim == null) {
            return null;
        }
        return new Snapshot(
                List.copyOf(years),
                new HashMap<>(unpaid),
                copyNotRepaid(scheduledNotRepaid),
                copyNotRepaid(askedNotRepaid),
                sim);
    }

    void restore(Snapshot snapshot) {
        years.clear();
        years.addAll(snapshot.years);
        unpaid.clear();
        unpaid.putAll(snapshot.unpaid);
        scheduledNotRepaid.clear();
        scheduledNotRepaid.putAll(copyNotRepaid(snapshot.scheduledNotRepaid));
        askedNotRepaid.clear();
        askedNotRepaid.putAll(copyNotRepaid(snapshot.askedNotRepaid));
        carried.clear();
        current = null;
        simulation.restore(snapshot.simulation);
    }

    private static Map<AccountId, NavigableMap<LocalDate, Money>> copyNotRepaid(
            Map<AccountId, NavigableMap<LocalDate, Money>> source) {
        var copy = new HashMap<AccountId, NavigableMap<LocalDate, Money>>(source.size());
        source.forEach((loan, byDate) -> copy.put(loan, new TreeMap<>(byDate)));
        return copy;
    }

    @RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
    static final class Snapshot implements CorporateRun.Snapshot {
        private final List<CorporationsYear> years;
        private final Map<AccountId, Money> unpaid;
        private final Map<AccountId, NavigableMap<LocalDate, Money>> scheduledNotRepaid;
        private final Map<AccountId, NavigableMap<LocalDate, Money>> askedNotRepaid;
        private final CorporateSimulation.Snapshot simulation;
    }
}
