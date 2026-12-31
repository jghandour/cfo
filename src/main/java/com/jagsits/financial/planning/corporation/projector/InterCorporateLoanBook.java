package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SimpleInterest;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.IncomeFromAssociatedCorporation;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoan;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanYear;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Tracks principal balances, FIFO unpaid interest tranches (Schedule 33 line 111 after 365 days), simple daily interest
 * accrual (ITA s. 12(3), s. 20(1)(c)(i)), s. 129(6) active-business eligibility across associated CCPCs, fixed-point
 * cash-flow reconciliation, and closing liquidation across all plan inter-corporate loans.
 *
 * <p>A loan runs by calendar year (interest settled each December 31, a plan convention), its interest accruing by day
 * (its segments). Each side takes it by its own taxation year ending in the calendar year being run: the lender's
 * income what accrued in its year's days (s. 12(3): what's paid on December 31 has accrued by then, so what's received
 * never runs ahead of it), the borrower's deduction the same for its year (s. 20(1)(c), accrual: a planner's
 * convention), each balance sheet at its own year end. A calendar year's interest is rounded once, as its tranche; its
 * part in a taxation year is what accrued to that year's end, rounded, less what accrued to the day before its start,
 * rounded, so the parts in two taxation years add up to it exactly, and a year ending December 31 takes all of it. The
 * taxation year that includes the start takes its days before it as well ({@link BeforeStart}).
 *
 * <p>Its cash goes to each side's taxation year by date ({@link #flowsFor}): a year ending on another day than December
 * 31 takes the calendar year before's flows dated in it (its December 31 settlement) with this one's to its end. What a
 * payer paid is known once its taxation year holding the day has run ({@link Paid}): until then the loan runs as asked
 * (or as the last run settled it), and when a payer pays otherwise than an earlier closed taxation year or committed
 * calendar year assumed, {@link #closeYears} and {@link #checkedAgainstFinal} record the settled payments in
 * {@code elections} ({@link LastRunPools}) so {@code PaymentRounds} reruns until both sides agree ({@link #commitYear}).
 */
final class InterCorporateLoanBook {

    private static final int LINE_111_DAYS = 365;

    enum ClosingMode {
        NONE,
        BORROWER_CLOSES,
        SETTLE_BY_FLOWS
    }

    @Builder(toBuilder = true)
    record BalanceSheetValues(
            Money receivableTotal,
            Money payableTotal,
            Money principalReceivable,
            Money principalPayable,
            Money otherIndebtedness) {

        static final BalanceSheetValues ZERO = BalanceSheetValues.builder()
                .receivableTotal(Money.ZERO)
                .payableTotal(Money.ZERO)
                .principalReceivable(Money.ZERO)
                .principalPayable(Money.ZERO)
                .otherIndebtedness(Money.ZERO)
                .build();

        BalanceSheetValues {
            requireNonNull(receivableTotal);
            requireNonNull(payableTotal);
            requireNonNull(principalReceivable);
            requireNonNull(principalPayable);
            requireNonNull(otherIndebtedness);
        }
    }

    @Builder(toBuilder = true)
    record ClosingOwed(CorporationId lenderId, Money interestOwed, Money principalOwed) {

        ClosingOwed {
            requireNonNull(lenderId);
            requireNonNull(interestOwed);
            requireNonNull(principalOwed);
        }

        Money total() {
            return interestOwed.plus(principalOwed);
        }
    }

    /**
     * Interest accruing on {@code principal} at {@code rate} each day from {@code from} to the day before {@code to}.
     */
    @Builder(toBuilder = true)
    private record Segment(LocalDate from, LocalDate to, Money principal, Rate rate) {

        private Segment {
            requireNonNull(from);
            requireNonNull(to);
            requireNonNull(principal);
            requireNonNull(rate);
        }

        /**
         * Its principal times rate times days, those to the end of {@code day}: a year's interest before its division.
         */
        WorkingMoney accruedThrough(LocalDate day) {
            LocalDate end = day.plusDays(1).isBefore(to) ? day.plusDays(1) : to;
            return end.isAfter(from)
                    ? principal.times(rate).times(ChronoUnit.DAYS.between(from, end))
                    : WorkingMoney.ZERO;
        }
    }

    /**
     * The interest that accrued before the plan's start, for the days of each side's taxation year that includes the
     * start before it (s. 12(3): what "accrues to it to the end of the year ... to the extent that the interest was not
     * included in computing its income for a preceding taxation year"; s. 20(1)(c) the borrower's the same; its T2 is
     * the whole year's, s. 249(1), as {@code Corporation.beforeStart}'s): the plan gives no earlier balance, so the
     * principal owed at the start is taken as owed on those days at the loan's rate, each calendar year's days over its
     * own length, rounded at the cent once; deducted from what the borrower's business had it the day before the start.
     * Its cash is the opening's: paid before the start, but for what {@code interestOwingAtStart} says is owing.
     */
    @Builder(toBuilder = true)
    private record BeforeStart(LocalDate start, Money principal, Rate rate, DeductibleFrom deductibleFrom) {

        private BeforeStart {
            requireNonNull(start);
            requireNonNull(principal);
            requireNonNull(rate);
            requireNonNull(deductibleFrom);
        }

        static @Nullable BeforeStart of(InterCorporateLoan loan, LocalDate start, Corporation borrower) {
            Money principal = loan.openingPrincipal();
            if (!principal.isPositive() || loan.getInterestRate().value().signum() <= 0) {
                return null;
            }
            return builder()
                    .start(start)
                    .principal(principal)
                    .rate(loan.getInterestRate())
                    .deductibleFrom(loan.findDeductibleFrom()
                            .orElseGet(() -> borrower.expensesDeductibleFrom(start.minusDays(1))))
                    .build();
        }

        /**
         * What accrued from {@code taxYear}'s first day to the day before the start: none where it starts on or after.
         */
        Money accruedIn(TaxYear taxYear) {
            WorkingMoney accrued = WorkingMoney.ZERO;
            for (LocalDate from = taxYear.start(); from.isBefore(start); ) {
                Year year = Year.from(from);
                LocalDate to = year.plusYears(1).atDay(1).isBefore(start)
                        ? year.plusYears(1).atDay(1)
                        : start;
                accrued = accrued.plus(principal
                        .times(rate)
                        .times(ChronoUnit.DAYS.between(from, to))
                        .dividedBy(BigDecimal.valueOf(year.length())));
                from = to;
            }
            return accrued.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
    }

    /**
     * What the loan's payers paid of what was asked of them (the lender its advances, the borrower its interest and
     * repayments), as far as their taxation years run tell: a payment dated on or before its payer's {@code through}
     * (its last taxation year closed, or the one closing) is what its run booked, none booked none paid; one dated
     * after it isn't known yet and is taken as asked.
     *
     * @param amounts what the payers' runs booked, by day and kind
     * @param lenderThrough the last day the lender's runs reach; none, no year of its run yet
     * @param borrowerThrough the same for the borrower
     */
    @Builder(toBuilder = true)
    private record Paid(
            Map<LastRunPools.LoanPaymentKey, Money> amounts,
            Map<LastRunPools.LoanPaymentKey, Money> seeded,
            @Nullable LocalDate lenderThrough,
            @Nullable LocalDate borrowerThrough) {

        /** Nothing run yet: everything as asked. */
        static final Paid AS_ASKED =
                builder().amounts(Map.of()).seeded(Map.of()).build();

        private Paid {
            amounts = Maps.copyOf(amounts);
            seeded = Map.copyOf(seeded);
        }

        /** Whether the payer's run has reached the payment's day. */
        boolean knows(LocalDate date, CorporateFlow.InterCorporateLoanFlow.Type kind) {
            LocalDate through =
                    kind == CorporateFlow.InterCorporateLoanFlow.Type.ADVANCE ? lenderThrough : borrowerThrough;
            return through != null && !date.isAfter(through);
        }

        /**
         * What was paid of {@code asked} on the day: at most it; where the payer's run hasn't reached it, the last
         * run's settled payment if any (M6d), else as asked.
         */
        Money of(LocalDate date, CorporateFlow.InterCorporateLoanFlow.Type kind, Money asked) {
            if (!asked.isPositive()) {
                return Money.ZERO;
            }
            var k = LastRunPools.LoanPaymentKey.builder().date(date).kind(kind).build();
            if (knows(date, kind)) {
                return amounts.getOrDefault(k, Money.ZERO).min(asked);
            }
            Money settled = seeded.get(k);
            return settled != null ? settled.min(asked) : asked;
        }

        /**
         * With what a cohort's runs booked: its members among the loan's parties known through their year ends
         * ({@code null}: not among it, known as far as before).
         */
        Paid with(
                Map<LastRunPools.LoanPaymentKey, Money> booked,
                @Nullable LocalDate lenderEnd,
                @Nullable LocalDate borrowerEnd) {
            Map<LastRunPools.LoanPaymentKey, Money> all = booked;
            if (!amounts.isEmpty()) {
                all = new HashMap<>(amounts);
                all.putAll(booked);
            }
            return builder()
                    .amounts(all)
                    .seeded(seeded)
                    .lenderThrough(lenderEnd != null ? lenderEnd : lenderThrough)
                    .borrowerThrough(borrowerEnd != null ? borrowerEnd : borrowerThrough)
                    .build();
        }
    }

    /**
     * What of a calendar year's run {@link #closeYears} made final: its flows on or before {@code through} and the
     * interest accrued to its end.
     */
    @Builder(toBuilder = true)
    private record Final(
            LocalDate through,
            List<CorporateFlow.InterCorporateLoanFlow> lenderFlows,
            List<CorporateFlow.InterCorporateLoanFlow> borrowerFlows,
            Money accrued) {

        private Final {
            requireNonNull(through);
            lenderFlows = List.copyOf(lenderFlows);
            borrowerFlows = List.copyOf(borrowerFlows);
            requireNonNull(accrued);
        }

        static Final of(LocalDate through, YearState state) {
            return builder()
                    .through(through)
                    .lenderFlows(dueBy(state.lenderFlows, through))
                    .borrowerFlows(dueBy(state.borrowerFlows, through))
                    .accrued(accruedThrough(state, through))
                    .build();
        }

        private static List<CorporateFlow.InterCorporateLoanFlow> dueBy(
                List<CorporateFlow.InterCorporateLoanFlow> flows, LocalDate through) {
            return flows.stream().filter(f -> !f.date().isAfter(through)).toList();
        }
    }

    @Builder(toBuilder = true)
    private record InterestTranche(LocalDate accruedOn, Money amount) {

        private InterestTranche {
            requireNonNull(accruedOn);
            requireNonNull(amount);
        }
    }

    @Builder(toBuilder = true)
    private record YearState(
            boolean activeInYear,
            ClosingMode closingMode,
            @Nullable LocalDate settlementDate,
            boolean closedLoan,
            Money openingPrincipal,
            Money principalAdvanced,
            Money principalRepaid,
            Money closingPrincipal,
            Money yearInterest,
            Money interestPaid,
            List<InterestTranche> closingTranches,
            Money closingInterestOwing,
            Money otherIndebtedness,
            Money closingShortfall,
            Money closingOwedInterest,
            Money closingOwedPrincipal,
            DeductibleFrom resolvedDeductibleFrom,
            List<CorporateFlow.InterCorporateLoanFlow> lenderFlows,
            List<CorporateFlow.InterCorporateLoanFlow> borrowerFlows,
            List<Segment> segments) {

        private static final YearState INACTIVE = YearState.builder()
                .activeInYear(false)
                .closingMode(ClosingMode.NONE)
                .closedLoan(false)
                .openingPrincipal(Money.ZERO)
                .principalAdvanced(Money.ZERO)
                .principalRepaid(Money.ZERO)
                .closingPrincipal(Money.ZERO)
                .yearInterest(Money.ZERO)
                .interestPaid(Money.ZERO)
                .closingTranches(List.of())
                .closingInterestOwing(Money.ZERO)
                .otherIndebtedness(Money.ZERO)
                .closingShortfall(Money.ZERO)
                .closingOwedInterest(Money.ZERO)
                .closingOwedPrincipal(Money.ZERO)
                .resolvedDeductibleFrom(DeductibleFrom.INVESTMENT_INCOME)
                .lenderFlows(List.of())
                .borrowerFlows(List.of())
                .segments(List.of())
                .build();

        private YearState {
            requireNonNull(closingMode);
            requireNonNull(openingPrincipal);
            requireNonNull(principalAdvanced);
            requireNonNull(principalRepaid);
            requireNonNull(closingPrincipal);
            requireNonNull(yearInterest);
            requireNonNull(interestPaid);
            closingTranches = List.copyOf(closingTranches);
            requireNonNull(closingInterestOwing);
            requireNonNull(otherIndebtedness);
            requireNonNull(closingShortfall);
            requireNonNull(closingOwedInterest);
            requireNonNull(closingOwedPrincipal);
            requireNonNull(resolvedDeductibleFrom);
            lenderFlows = List.copyOf(lenderFlows);
            borrowerFlows = List.copyOf(borrowerFlows);
            segments = List.copyOf(segments);
        }
    }

    private static final class LoanEntry {
        private final InterCorporateLoan loan;
        private final Money openingPrincipalAtPlanStart;
        private final List<InterestTranche> openingTranchesAtPlanStart;
        private Money committedPrincipal;
        private List<InterestTranche> committedInterestTranches;
        private boolean committedClosed;
        private @Nullable YearState current;
        /**
         * The calendar year before {@code current}'s, as committed: a taxation year ending in this one holds its end.
         */
        private @Nullable YearState previous;
        /** The interest accrued before the plan's start; none where nothing accrues. */
        private final @Nullable BeforeStart beforeStart;
        /** What {@link #closeYears} made final of {@code current}'s year. */
        private @Nullable Final fixed;
        /** What its payers paid, as the taxation years closed so far tell; its amounts those of the year being run. */
        private Paid closed = Paid.AS_ASKED;
        /** The same with the runs of the cohort last reconciled, which its close makes {@code closed}; none since. */
        private @Nullable Paid reconciled;
        /**
         * Payments of the calendar year before, already committed, that a payer of the cohort last reconciled paid
         * otherwise (M6d); none where it paid as committed.
         */
        private @Nullable PaidOtherwise paidOtherwise;
        /**
         * Settled payments accumulated across cohorts within this run for the prior calendar year (M6d), so a later
         * cohort's override doesn't clobber an earlier cohort's.
         */
        private @Nullable Map<LastRunPools.LoanPaymentKey, Money> priorSettled;

        private LoanEntry(InterCorporateLoan loan, LocalDate startDate, Corporation borrower) {
            this.loan = loan;
            this.beforeStart = BeforeStart.of(loan, startDate, borrower);
            this.openingPrincipalAtPlanStart = loan.openingPrincipal();
            this.openingTranchesAtPlanStart = loan.getInterestOwingAtStart().isPositive()
                    ? List.of(InterestTranche.builder()
                            .accruedOn(startDate.minusDays(1))
                            .amount(loan.getInterestOwingAtStart())
                            .build())
                    : List.of();
            this.committedPrincipal = this.openingPrincipalAtPlanStart;
            this.committedInterestTranches = this.openingTranchesAtPlanStart;
        }
    }

    private final Timeline timeline;
    private final LifeEvents events;
    private final Associations associations;
    private final Map<CorporationId, Corporation> corporations;
    private final Map<InterCorporateLoanId, LoanEntry> entries;
    private final LastRunPools elections;
    /** The calendar year being run (prepareYear, reconcile). */
    private @Nullable Year running;

    InterCorporateLoanBook(
            List<InterCorporateLoan> loans,
            Timeline timeline,
            LifeEvents events,
            Associations associations,
            List<Corporation> corporations) {
        this(loans, timeline, events, associations, corporations, LastRunPools.NONE);
    }

    InterCorporateLoanBook(
            List<InterCorporateLoan> loans,
            Timeline timeline,
            LifeEvents events,
            Associations associations,
            List<Corporation> corporations,
            LastRunPools elections) {
        this.timeline = requireNonNull(timeline);
        this.events = requireNonNull(events);
        this.associations = requireNonNull(associations);
        this.elections = requireNonNull(elections);
        var corpMap = new LinkedHashMap<CorporationId, Corporation>();
        corporations.forEach(c -> corpMap.put(c.getId(), c));
        this.corporations = unmodifiableMap(corpMap);
        if (loans.isEmpty()) {
            this.entries = Map.of();
        } else {
            var entryMap = new LinkedHashMap<InterCorporateLoanId, LoanEntry>();
            for (var loan : loans) {
                entryMap.put(
                        loan.getId(),
                        new LoanEntry(
                                loan, timeline.startDate(), getRequired(this.corporations, loan.getBorrowerId())));
            }
            this.entries = unmodifiableMap(entryMap);
        }
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Opening loan balances at plan start before any year starts. */
    BalanceSheetValues openingBalances(CorporationId id) {
        if (entries.isEmpty()) {
            return BalanceSheetValues.ZERO;
        }
        Money recPrincipal = Money.ZERO;
        Money payPrincipal = Money.ZERO;
        Money recTotal = Money.ZERO;
        Money payTotal = Money.ZERO;
        for (var entry : entries.values()) {
            Money owed = entry.openingPrincipalAtPlanStart.plus(sumTranches(entry.openingTranchesAtPlanStart));
            if (id.equals(entry.loan.getLenderId())) {
                recPrincipal = recPrincipal.plus(entry.openingPrincipalAtPlanStart);
                recTotal = recTotal.plus(owed);
            } else if (id.equals(entry.loan.getBorrowerId())) {
                payPrincipal = payPrincipal.plus(entry.openingPrincipalAtPlanStart);
                payTotal = payTotal.plus(owed);
            }
        }
        return BalanceSheetValues.builder()
                .receivableTotal(recTotal)
                .payableTotal(payTotal)
                .principalReceivable(recPrincipal)
                .principalPayable(payPrincipal)
                .otherIndebtedness(Money.ZERO)
                .build();
    }

    /**
     * Prepares Round 1 scheduled loan states assuming scheduled flows fund as settled in the last run, else in full.
     */
    void prepareYear(Year y, @Nullable LocalDate endsOn) {
        if (entries.isEmpty()) {
            return;
        }
        running = y;
        for (var entry : entries.values()) {
            var lastRun = elections.loanPayments(entry.loan.getId(), y);
            if (!lastRun.isEmpty()) {
                entry.closed =
                        entry.closed.toBuilder().seeded(Map.copyOf(lastRun)).build();
            } else if (!entry.closed.seeded().isEmpty()) {
                entry.closed = entry.closed.toBuilder().seeded(Map.of()).build();
            }
            entry.current = checkedAgainstFinal(entry, simulateLoan(entry, y, endsOn, entry.closed), y);
        }
    }

    /**
     * Reconciles every loan against what each of the cohort's corporations actually funded in its current run: a
     * payment by one of them dated on or before its year end is what its run booked; one by a corporation outside the
     * cohort is what its year closed earlier booked, and as asked where its year holding the day is still to run. Every
     * year ending December 31, the cohort is the year's corporations and every payment is what the runs booked.
     */
    void reconcile(Year y, List<Corporation> cohort, Counterparties counterparties, @Nullable LocalDate endsOn) {
        if (entries.isEmpty()) {
            return;
        }
        running = y;
        var years = new LinkedHashMap<CorporationId, TaxYear>(cohort.size());
        for (var c : cohort) {
            years.put(c.getId(), taxYear(c.getId()));
        }
        reconcile(y, years, counterparties, endsOn);
    }

    /**
     * As {@link #reconcile(Year, List, Counterparties, LocalDate)}, taking each closing cohort member's exact
     * {@link TaxYear}.
     */
    void reconcile(
            Year y,
            Map<CorporationId, TaxYear> closingYears,
            Counterparties counterparties,
            @Nullable LocalDate endsOn) {
        if (entries.isEmpty()) {
            return;
        }
        var paidByLoan = paidByLoan(closingYears.keySet(), counterparties::booked);
        running = y;
        for (var entry : entries.values()) {
            var booked = paidByLoan.getOrDefault(entry.loan.getId(), Map.of());
            var lenderYear = closingYears.get(entry.loan.getLenderId());
            var borrowerYear = closingYears.get(entry.loan.getBorrowerId());
            var paid = entry.closed.with(
                    booked,
                    lenderYear == null ? null : lenderYear.end(),
                    borrowerYear == null ? null : borrowerYear.end());
            entry.reconciled = paid;
            entry.paidOtherwise = paidOtherwise(entry, y, booked, lenderYear, borrowerYear);
            // Not checked against what's final here: a round on the way may be short of what its last one pays.
            entry.current = simulateLoan(entry, y, endsOn, paid);
        }
    }

    /**
     * In the plan's last calendar year, checks and reconciles inter-corporate loan payments dated in the year by a
     * payer whose taxation year is still open past December 31 (and therefore never closes in the plan) against what
     * its open year's run through December 31 actually funded: if a counterparty already closed on December 31 with a
     * different figure, {@link #checkedAgainstFinal} records the settled payments in {@code elections} so
     * {@code PaymentRounds} converges on the next run.
     */
    void reconcileOpenAtPlanEnd(Year y, Map<CorporationId, List<CorporateFlow>> openBooked) {
        if (entries.isEmpty() || openBooked.isEmpty()) {
            return;
        }
        var paidByLoan = paidByLoan(openBooked.keySet(), id -> getRequired(openBooked, id));
        LocalDate lastDay = Years.lastDay(y);
        running = y;
        for (var entry : entries.values()) {
            boolean lenderOpen = openBooked.containsKey(entry.loan.getLenderId());
            boolean borrowerOpen = openBooked.containsKey(entry.loan.getBorrowerId());
            if (!lenderOpen && !borrowerOpen) {
                continue;
            }
            var booked = paidByLoan.getOrDefault(entry.loan.getId(), Map.of());
            var paid = entry.closed.with(booked, lenderOpen ? lastDay : null, borrowerOpen ? lastDay : null);
            var state = checkedAgainstFinal(entry, simulateLoan(entry, y, null, paid), y);
            entry.current = state;
            entry.closed = paid;
        }
    }

    private static Map<InterCorporateLoanId, Map<LastRunPools.LoanPaymentKey, Money>> paidByLoan(
            Collection<CorporationId> corpIds, Function<CorporationId, List<CorporateFlow>> bookedOf) {
        var paidByLoan = new HashMap<InterCorporateLoanId, Map<LastRunPools.LoanPaymentKey, Money>>();
        for (var corpId : corpIds) {
            for (var flow : bookedOf.apply(corpId)) {
                if (!corpId.equals(flow.corporationId())) {
                    continue;
                }
                if (flow instanceof CorporateFlow.InterCorporateLoanFlow loanFlow) {
                    paidByLoan
                            .computeIfAbsent(loanFlow.loanId(), _ -> new HashMap<>())
                            .merge(
                                    LastRunPools.LoanPaymentKey.builder()
                                            .date(loanFlow.date())
                                            .kind(loanFlow.type())
                                            .build(),
                                    loanFlow.amount(),
                                    Money::plus);
                }
            }
        }
        return paidByLoan;
    }

    /** Overrides and total move for a payer whose taxation year started in the prior committed calendar year (M6d). */
    @Builder
    private record PaidOtherwise(Map<LastRunPools.LoanPaymentKey, Money> overrides, Money delta) {
        PaidOtherwise {
            overrides = Maps.copyOf(overrides);
        }
    }

    /**
     * What a payer of the cohort, its taxation year begun in the calendar year before, paid of a flow of that year
     * otherwise than its run, already committed, has it (commitYear committed it as asked: its payer's year was still
     * to run); none where each was paid as committed, and none for a year beginning January 1 (it reaches no year
     * before).
     */
    private static @Nullable PaidOtherwise paidOtherwise(
            LoanEntry entry,
            Year y,
            Map<LastRunPools.LoanPaymentKey, Money> booked,
            @Nullable TaxYear lenderYear,
            @Nullable TaxYear borrowerYear) {
        LocalDate first = y.atDay(1);
        boolean lenderEarlier = lenderYear != null && lenderYear.start().isBefore(first);
        boolean borrowerEarlier = borrowerYear != null && borrowerYear.start().isBefore(first);
        if (!lenderEarlier && !borrowerEarlier) {
            return null;
        }
        var committed = entry.previous;
        var overrides = new LinkedHashMap<LastRunPools.LoanPaymentKey, Money>();
        Money delta = Money.ZERO;
        if (lenderEarlier) {
            var was = new HashMap<LastRunPools.LoanPaymentKey, Money>();
            if (committed != null) {
                for (var flow : committed.borrowerFlows) {
                    if (flow.goesToTheBorrower()
                            && !flow.date().isBefore(requireNonNull(lenderYear).start())) {
                        was.merge(key(flow.date(), flow.type()), flow.amount(), Money::plus);
                    }
                }
            }
            delta = delta.plus(collectOtherwise(was, booked, first, true, overrides));
        }
        if (borrowerEarlier) {
            var was = new HashMap<LastRunPools.LoanPaymentKey, Money>();
            if (committed != null) {
                for (var flow : committed.lenderFlows) {
                    if (flow.date().isBefore(requireNonNull(borrowerYear).start())) {
                        continue;
                    }
                    if (!flow.goesToTheBorrower()) {
                        was.merge(key(flow.date(), flow.type()), flow.amount(), Money::plus);
                    }
                }
            }
            delta = delta.plus(collectOtherwise(was, booked, first, false, overrides));
        }
        return overrides.isEmpty()
                ? null
                : PaidOtherwise.builder().overrides(overrides).delta(delta).build();
    }

    private static LastRunPools.LoanPaymentKey key(LocalDate date, CorporateFlow.InterCorporateLoanFlow.Type kind) {
        return LastRunPools.LoanPaymentKey.builder().date(date).kind(kind).build();
    }

    /**
     * Records every payment dated before {@code first} that its run booked otherwise than {@code was}, what the
     * calendar year before committed of them: the lender's advances, or the borrower's interest and repayments.
     */
    private static Money collectOtherwise(
            Map<LastRunPools.LoanPaymentKey, Money> was,
            Map<LastRunPools.LoanPaymentKey, Money> booked,
            LocalDate first,
            boolean advances,
            Map<LastRunPools.LoanPaymentKey, Money> overrides) {
        var now = new HashMap<LastRunPools.LoanPaymentKey, Money>();
        booked.forEach((key, amount) -> {
            if (key.date().isBefore(first)
                    && (key.kind() == CorporateFlow.InterCorporateLoanFlow.Type.ADVANCE) == advances
                    && amount.isPositive()) {
                now.put(key, amount);
            }
        });
        var keys = new TreeSet<LastRunPools.LoanPaymentKey>(Comparator.comparing(LastRunPools.LoanPaymentKey::date)
                .thenComparing(LastRunPools.LoanPaymentKey::kind));
        keys.addAll(was.keySet());
        keys.addAll(now.keySet());
        Money delta = Money.ZERO;
        for (var key : keys) {
            Money committed = was.getOrDefault(key, Money.ZERO);
            Money paid = now.getOrDefault(key, Money.ZERO);
            if (!committed.equals(paid)) {
                overrides.put(key, paid);
                delta = delta.plus(committed.minus(paid).abs());
            }
        }
        return delta;
    }

    /**
     * The cohort's taxation years are closed, its last round run: for each loan one of them is party to, what its run
     * has dated on or before the year end is final, its flows and the interest accrued to it, and what the cohort's
     * payers paid is what's known of them from here. Where a later close or commit moves what an earlier close or
     * committed calendar year assumed (M6d), the settled payments are recorded in {@code elections} so
     * {@code PaymentRounds} reruns from them until settled.
     */
    void closeYears(List<Corporation> cohort) {
        if (entries.isEmpty()) {
            return;
        }
        var years = new LinkedHashMap<CorporationId, TaxYear>(cohort.size());
        for (var c : cohort) {
            years.put(c.getId(), taxYear(c.getId()));
        }
        closeYears(years);
    }

    /** As {@link #closeYears(List)}, taking each closing cohort member's exact {@link TaxYear}. */
    void closeYears(Map<CorporationId, TaxYear> closingYears) {
        if (entries.isEmpty()) {
            return;
        }
        Year y = requireNonNull(running);
        for (var entry : entries.values()) {
            var lenderYear = closingYears.get(entry.loan.getLenderId());
            var borrowerYear = closingYears.get(entry.loan.getBorrowerId());
            if (lenderYear == null && borrowerYear == null) {
                continue;
            }
            if (entry.paidOtherwise != null) {
                Year prior = y.minusYears(1);
                var settled = entry.priorSettled != null
                        ? new LinkedHashMap<>(entry.priorSettled)
                        : new LinkedHashMap<>(elections.loanPayments(entry.loan.getId(), prior));
                if (entry.priorSettled == null && entry.previous != null) {
                    settled.putAll(actualPaid(entry.previous));
                }
                entry.paidOtherwise.overrides().forEach((k, amount) -> settled.put(k, amount));
                entry.priorSettled = settled;
                elections.settledLoanPayments(entry.loan.getId(), prior, settled);
                elections.loanShortfallMoved(
                        entry.loan.getId(), prior, entry.paidOtherwise.delta().max(Money.CENT));
            }
            var reconciled = entry.reconciled;
            if (reconciled != null) {
                entry.closed = reconciled;
                entry.reconciled = null;
            }
            var state = entry.current;
            if (state == null) {
                continue;
            }
            checkedAgainstFinal(entry, state, y);
            LocalDate through =
                    lenderYear == null ? requireNonNull(borrowerYear).end() : lenderYear.end();
            if (borrowerYear != null && borrowerYear.end().isAfter(through)) {
                through = borrowerYear.end();
            }
            if (entry.fixed == null || through.isAfter(entry.fixed.through())) {
                entry.fixed = Final.of(through, state);
            }
        }
    }

    private YearState checkedAgainstFinal(LoanEntry entry, YearState state, Year y) {
        var fixed = entry.fixed;
        if (fixed != null) {
            var now = Final.of(fixed.through(), state);
            if (!fixed.equals(now)) {
                var settled = new LinkedHashMap<>(elections.loanPayments(entry.loan.getId(), y));
                settled.putAll(actualPaid(state));
                // Include zero overrides for any flow that fixed had paid which state no longer paid.
                for (var flow : received(fixed.borrowerFlows(), fixed.lenderFlows())) {
                    settled.putIfAbsent(key(flow.date(), flow.type()), Money.ZERO);
                }
                Money moved = finalDelta(fixed, now).max(Money.CENT);
                elections.settledLoanPayments(entry.loan.getId(), y, settled);
                elections.loanShortfallMoved(entry.loan.getId(), y, moved);
                entry.fixed = now;
            }
        }
        return state;
    }

    private static Map<LastRunPools.LoanPaymentKey, Money> actualPaid(YearState state) {
        var paid = new LinkedHashMap<LastRunPools.LoanPaymentKey, Money>();
        for (var flow : received(state.borrowerFlows, state.lenderFlows)) {
            paid.merge(key(flow.date(), flow.type()), flow.amount(), Money::plus);
        }
        return paid;
    }

    /**
     * A loan's payments as their receivers got them: the advances among the borrower's flows, then the repayments and
     * the interest among the lender's (each side's list also holds what it was asked to pay).
     */
    private static List<CorporateFlow.InterCorporateLoanFlow> received(
            List<CorporateFlow.InterCorporateLoanFlow> borrowerFlows,
            List<CorporateFlow.InterCorporateLoanFlow> lenderFlows) {
        var received = new ArrayList<CorporateFlow.InterCorporateLoanFlow>(borrowerFlows.size() + lenderFlows.size());
        for (var flow : borrowerFlows) {
            if (flow.goesToTheBorrower()) {
                received.add(flow);
            }
        }
        for (var flow : lenderFlows) {
            if (!flow.goesToTheBorrower()) {
                received.add(flow);
            }
        }
        return received;
    }

    /** The payments received ({@link #received}) on the days {@code dated} admits, added up by what they are. */
    private static CorporateFlow.InterCorporateLoanFlow.Payments paid(
            List<CorporateFlow.InterCorporateLoanFlow> borrowerFlows,
            List<CorporateFlow.InterCorporateLoanFlow> lenderFlows,
            Predicate<LocalDate> dated) {
        var paid = CorporateFlow.InterCorporateLoanFlow.Payments.NONE;
        for (var flow : received(borrowerFlows, lenderFlows)) {
            if (dated.test(flow.date())) {
                paid = paid.plus(flow);
            }
        }
        return paid;
    }

    private static Money finalDelta(Final was, Final now) {
        Money moved = was.accrued().minus(now.accrued()).abs();
        var a = flowAmounts(was);
        var b = flowAmounts(now);
        var keys = new LinkedHashSet<LastRunPools.LoanPaymentKey>(a.keySet());
        keys.addAll(b.keySet());
        for (var k : keys) {
            moved = moved.plus(a.getOrDefault(k, Money.ZERO)
                    .minus(b.getOrDefault(k, Money.ZERO))
                    .abs());
        }
        return moved;
    }

    private static Map<LastRunPools.LoanPaymentKey, Money> flowAmounts(Final f) {
        var map = new LinkedHashMap<LastRunPools.LoanPaymentKey, Money>();
        for (var flow : received(f.borrowerFlows(), f.lenderFlows())) {
            map.merge(key(flow.date(), flow.type()), flow.amount(), Money::plus);
        }
        return map;
    }

    /**
     * The loans' cash flows {@code id}'s taxation year takes, by date: those of the calendar year being run dated in
     * it, and, where it began in the calendar year before, that year's dated in it, as committed (a June 30 year's
     * December 31 settlement). A year ending December 31 takes the calendar year's, every one.
     */
    List<CorporateFlow> flowsFor(CorporationId id, TaxYear taxYear) {
        if (entries.isEmpty()) {
            return List.of();
        }
        var flows = new ArrayList<CorporateFlow>();
        var year = running;
        boolean reachesBefore = year != null && taxYear.start().isBefore(year.atDay(1));
        for (var entry : entries.values()) {
            boolean lends = id.equals(entry.loan.getLenderId());
            if (!lends && !id.equals(entry.loan.getBorrowerId())) {
                continue;
            }
            var before = entry.previous;
            if (reachesBefore && before != null && before.activeInYear) {
                flows.addAll(datedIn(taxYear, lends ? before.lenderFlows : before.borrowerFlows));
            }
            var state = entry.current;
            if (state != null && state.activeInYear) {
                flows.addAll(datedIn(taxYear, lends ? state.lenderFlows : state.borrowerFlows));
            }
        }
        return flows;
    }

    /** The flows dated in the taxation year: the list given where every one is. */
    private static List<CorporateFlow.InterCorporateLoanFlow> datedIn(
            TaxYear taxYear, List<CorporateFlow.InterCorporateLoanFlow> flows) {
        for (var flow : flows) {
            if (!taxYear.contains(flow.date())) {
                return flows.stream().filter(f -> taxYear.contains(f.date())).toList();
            }
        }
        return flows;
    }

    /** Closing payoffs owed by {@code borrowerId} when settling its closing liabilities pro rata. */
    Map<InterCorporateLoanId, ClosingOwed> closingOwedByBorrower(CorporationId borrowerId) {
        if (entries.isEmpty()) {
            return Map.of();
        }
        var owed = new LinkedHashMap<InterCorporateLoanId, ClosingOwed>();
        for (var entry : entries.values()) {
            var state = entry.current;
            if (state != null
                    && state.activeInYear
                    && state.closingMode == ClosingMode.BORROWER_CLOSES
                    && borrowerId.equals(entry.loan.getBorrowerId())) {
                Money interest = state.closingOwedInterest;
                Money principal = state.closingOwedPrincipal;
                if (interest.isPositive() || principal.isPositive()) {
                    owed.put(
                            entry.loan.getId(),
                            ClosingOwed.builder()
                                    .lenderId(entry.loan.getLenderId())
                                    .interestOwed(interest)
                                    .principalOwed(principal)
                                    .build());
                }
            }
        }
        return owed;
    }

    BalanceSheetValues balanceSheetValues(CorporationId id) {
        return balanceSheetValues(id, false, null);
    }

    /** Balance sheet values at the end of {@code day} (e.g. a December 31 valuation of an open fiscal year). */
    BalanceSheetValues balanceSheetValuesAt(CorporationId id, LocalDate day) {
        return balanceSheetValues(id, false, day);
    }

    /** Liabilities recognized by the corporations statute's dividend solvency test before uncollectible closing balances are extinguished. */
    Money solvencyPayable(CorporationId id) {
        return balanceSheetValues(id, true, null).payableTotal();
    }

    /** As {@link #solvencyPayable(CorporationId)}, evaluated at the end of {@code day}. */
    Money solvencyPayableAt(CorporationId id, LocalDate day) {
        return balanceSheetValues(id, true, day).payableTotal();
    }

    private BalanceSheetValues balanceSheetValues(
            CorporationId id, boolean includeClosingBorrowerUnpaid, @Nullable LocalDate asOfDay) {
        if (entries.isEmpty()) {
            return BalanceSheetValues.ZERO;
        }
        Money recPrincipal = Money.ZERO;
        Money payPrincipal = Money.ZERO;
        Money recTotal = Money.ZERO;
        Money payTotal = Money.ZERO;
        Money otherIndebtedness = Money.ZERO;
        for (var entry : entries.values()) {
            var state = entry.current;
            Money prin;
            Money interestOwing;
            Money line111;
            var party = id.equals(entry.loan.getLenderId()) || id.equals(entry.loan.getBorrowerId());
            LocalDate yearEnd = state != null && party
                    ? (asOfDay != null ? asOfDay : (hasOwnYearEnd(id) ? yearEnd(id) : null))
                    : null;
            if (state != null
                    && yearEnd != null
                    && state.activeInYear
                    && state.settlementDate != null
                    && yearEnd.isBefore(state.settlementDate)) {
                // Its year ends before the loan's settlement this calendar year: owed at its year end.
                var owed = owedOn(entry, state, yearEnd);
                prin = owed.principal();
                interestOwing = owed.interest();
                line111 = owed.over365Days();
            } else if (state != null) {
                prin = state.closingPrincipal;
                interestOwing = state.closingInterestOwing;
                line111 = state.otherIndebtedness;
                if (includeClosingBorrowerUnpaid
                        && state.closingMode == ClosingMode.BORROWER_CLOSES
                        && id.equals(entry.loan.getBorrowerId())) {
                    interestOwing = interestOwing.plus(state.closingShortfall);
                }
            } else if (entry.committedClosed) {
                prin = Money.ZERO;
                interestOwing = Money.ZERO;
                line111 = Money.ZERO;
            } else {
                prin = entry.committedPrincipal;
                interestOwing = sumTranches(entry.committedInterestTranches);
                line111 = Money.ZERO;
            }
            Money total = prin.plus(interestOwing);
            if (id.equals(entry.loan.getLenderId())) {
                recPrincipal = recPrincipal.plus(prin);
                recTotal = recTotal.plus(total);
            } else if (id.equals(entry.loan.getBorrowerId())) {
                payPrincipal = payPrincipal.plus(prin);
                payTotal = payTotal.plus(total);
                otherIndebtedness = otherIndebtedness.plus(line111);
            }
        }
        return BalanceSheetValues.builder()
                .receivableTotal(recTotal)
                .payableTotal(payTotal)
                .principalReceivable(recPrincipal)
                .principalPayable(payPrincipal)
                .otherIndebtedness(otherIndebtedness)
                .build();
    }

    /**
     * Live inter-corporate loan receivable/payable as of {@code day} during an opened year for freeze valuations: what
     * the calendar year before committed, moved by the flows since. Those are {@code bookedFlows}' dated in the
     * calendar year being run and, where {@code taxYear} began after its first day (a June 30 year opened July 1), the
     * loan's own of the days before it, in a year of its closed.
     *
     * @param taxYear its open taxation year, whose run booked {@code bookedFlows}
     */
    BalanceSheetValues balanceSheetValuesOn(
            CorporationId id, Year y, LocalDate day, TaxYear taxYear, List<CorporateFlow> bookedFlows) {
        if (entries.isEmpty()) {
            return BalanceSheetValues.ZERO;
        }
        // The committed balances are the day before this one's.
        LocalDate first = running == null ? taxYear.start() : running.atDay(1);
        Money recPrincipal = Money.ZERO;
        Money payPrincipal = Money.ZERO;
        Money recTotal = Money.ZERO;
        Money payTotal = Money.ZERO;
        for (var entry : entries.values()) {
            if (entry.committedClosed
                    || (!id.equals(entry.loan.getLenderId()) && !id.equals(entry.loan.getBorrowerId()))) {
                continue;
            }
            if (events.dissolvedBy(entry.loan.getLenderId(), y) || events.dissolvedBy(entry.loan.getBorrowerId(), y)) {
                continue;
            }
            var paid = CorporateFlow.InterCorporateLoanFlow.Payments.NONE;
            var earlier = entry.current;
            if (taxYear.start().isAfter(first) && earlier != null && earlier.activeInYear) {
                paid = paid(earlier.borrowerFlows, earlier.lenderFlows, date -> date.isBefore(taxYear.start()));
            }
            for (var flow : bookedFlows) {
                if (flow.date().isAfter(day) || flow.date().isBefore(first)) {
                    continue;
                }
                if (flow instanceof CorporateFlow.InterCorporateLoanFlow ofALoan
                        && entry.loan.getId().equals(ofALoan.loanId())) {
                    paid = paid.plus(ofALoan);
                }
            }
            Money prin = entry.committedPrincipal
                    .plus(paid.advanced())
                    .minus(paid.repaid())
                    .atLeastZero();
            Money priorInt = sumTranches(entry.committedInterestTranches);
            var state = entry.current;
            Money yearInt = state != null && state.activeInYear && state.closingMode == ClosingMode.NONE
                    ? accruedThrough(state, day)
                    : Money.ZERO;
            Money owingInt = priorInt.plus(yearInt).minus(paid.interest()).atLeastZero();
            Money total = prin.plus(owingInt);
            if (id.equals(entry.loan.getLenderId())) {
                recPrincipal = recPrincipal.plus(prin);
                recTotal = recTotal.plus(total);
            } else {
                payPrincipal = payPrincipal.plus(prin);
                payTotal = payTotal.plus(total);
            }
        }
        return BalanceSheetValues.builder()
                .receivableTotal(recTotal)
                .payableTotal(payTotal)
                .principalReceivable(recPrincipal)
                .principalPayable(payPrincipal)
                .otherIndebtedness(Money.ZERO)
                .build();
    }

    /** Whether the corporation lends or borrows on one of the plan's inter-corporate loans. */
    boolean isParty(CorporationId id) {
        return entries.values().stream()
                .anyMatch(entry -> id.equals(entry.loan.getLenderId()) || id.equals(entry.loan.getBorrowerId()));
    }

    boolean hasLoansAsLender(CorporationId lenderId) {
        return entries.values().stream().anyMatch(entry -> lenderId.equals(entry.loan.getLenderId()));
    }

    /**
     * The lender's interest income for its taxation year ending in the calendar year being run: what accrued in its
     * days (s. 12(3)), paid or not. What it has received by its year end never runs ahead of what accrued by then. The
     * days before the plan's start are its year's whatever the loan's calendar year running is (accruedIn), an inactive
     * one too: where the borrower was wound up in the calendar year before, the lender's taxation year begun in that
     * year and holding the start still takes them, with that year's accrual. A plan whose years all end December 31
     * never has both: its year holding the start is the plan's first, in which no corporation is wound up by its first
     * day and a loan with principal owed at the start is active.
     */
    Money lenderInterestIncome(CorporationId lenderId) {
        return entries.isEmpty() ? Money.ZERO : lenderInterestIncome(lenderId, taxYear(lenderId));
    }

    Money lenderInterestIncome(CorporationId lenderId, TaxYear taxYear) {
        if (entries.isEmpty()) {
            return Money.ZERO;
        }
        Money sum = Money.ZERO;
        for (var entry : entries.values()) {
            var state = entry.current;
            if (state != null && lenderId.equals(entry.loan.getLenderId())) {
                requireReceivedAccrued(entry, state, taxYear.end());
                sum = sum.plus(accruedIn(entry, taxYear, _ -> true));
            }
        }
        return sum;
    }

    Money deductibleFromBusiness(CorporationId borrowerId) {
        return entries.isEmpty()
                ? Money.ZERO
                : deductible(borrowerId, taxYear(borrowerId), DeductibleFrom.BUSINESS_INCOME);
    }

    Money deductibleFromBusiness(CorporationId borrowerId, TaxYear taxYear) {
        return deductible(borrowerId, taxYear, DeductibleFrom.BUSINESS_INCOME);
    }

    Money deductibleFromInvestment(CorporationId borrowerId) {
        return entries.isEmpty()
                ? Money.ZERO
                : deductible(borrowerId, taxYear(borrowerId), DeductibleFrom.INVESTMENT_INCOME);
    }

    Money deductibleFromInvestment(CorporationId borrowerId, TaxYear taxYear) {
        return deductible(borrowerId, taxYear, DeductibleFrom.INVESTMENT_INCOME);
    }

    private Money deductible(CorporationId borrowerId, TaxYear taxYear, DeductibleFrom target) {
        if (entries.isEmpty()) {
            return Money.ZERO;
        }
        Money sum = Money.ZERO;
        for (var entry : entries.values()) {
            if (entry.current != null
                    && borrowerId.equals(entry.loan.getBorrowerId())
                    && entry.loan.isInterestDeductible()) {
                // s. 20(1)(c): what accrued in the borrower's own year, each calendar year's part by where it's
                // deducted.
                sum = sum.plus(accruedIn(entry, taxYear, from -> from == target));
            }
        }
        return sum;
    }

    List<IncomeFromAssociatedCorporation> fromAssociatedCorporations(
            CorporationId lenderId, Year year, Predicate<CorporationId> carriesOnPersonalServicesBusiness) {
        if (entries.isEmpty()) {
            return List.of();
        }
        return fromAssociatedCorporations(
                lenderId, getRequired(corporations, lenderId).taxYearEndingIn(year), carriesOnPersonalServicesBusiness);
    }

    List<IncomeFromAssociatedCorporation> fromAssociatedCorporations(
            CorporationId lenderId, TaxYear lenderYear, Predicate<CorporationId> carriesOnPersonalServicesBusiness) {
        if (entries.isEmpty()) {
            return List.of();
        }
        var rows = new ArrayList<IncomeFromAssociatedCorporation>();
        for (var entry : entries.values()) {
            if (entry.current == null || !lenderId.equals(entry.loan.getLenderId())) {
                continue;
            }
            // s. 129(6): the amount included in the lender's income for its year, as far as the borrower deducts it (in
            // any year) from an active business.
            Money fromBusiness = entry.loan.isInterestDeductible()
                    ? accruedIn(entry, lenderYear, from -> from == DeductibleFrom.BUSINESS_INCOME)
                    : Money.ZERO;
            Money portion =
                    fromBusiness.isPositive() && associatedActive(entry, lenderYear, carriesOnPersonalServicesBusiness)
                            ? fromBusiness
                            : Money.ZERO;
            if (portion.isPositive()) {
                rows.add(IncomeFromAssociatedCorporation.builder()
                        .payerId(entry.loan.getBorrowerId())
                        .deductiblePortion(portion)
                        .expenses(Money.ZERO)
                        .payerNotACcpcOrElected(false)
                        .build());
            }
        }
        return rows;
    }

    List<Warning> warnings(Year y) {
        if (entries.isEmpty()) {
            return List.of();
        }
        var warnings = new ArrayList<Warning>();
        for (var entry : entries.values()) {
            var state = entry.current;
            if (state != null && state.activeInYear && state.closedLoan && state.closingShortfall.isPositive()) {
                var loan = entry.loan;
                String borrowerName =
                        getRequired(corporations, loan.getBorrowerId()).displayName();
                String lenderName =
                        getRequired(corporations, loan.getLenderId()).displayName();
                warnings.add(Warning.builder()
                        .year(y)
                        .code("INTER_CORPORATE_LOAN_NOT_REPAID")
                        .about(List.of(loan.getBorrowerId(), loan.getLenderId(), loan.getId()))
                        .amount(state.closingShortfall)
                        .message(String.format(
                                "%s couldn't repay this of %s to %s on closing: the unpaid balance is lost to %s.",
                                borrowerName, loan.displayName(), lenderName, lenderName))
                        .build());
            }
        }
        return warnings;
    }

    /**
     * Commits the settled year's states into next year's openings and builds the year projection rows. A payment of the
     * year whose payer's taxation year holding its day is still to run (a June 30 borrower's December 31 settlement) is
     * committed as asked (or as last settled); when that year later closes with a different payment,
     * {@link #closeYears} records the settled override in {@code elections} so {@code PaymentRounds} converges across
     * runs.
     */
    Map<InterCorporateLoanId, InterCorporateLoanYear> commitYear(
            Year y, Predicate<CorporationId> carriesOnPersonalServicesBusiness) {
        if (entries.isEmpty()) {
            return Map.of();
        }
        var rows = new LinkedHashMap<InterCorporateLoanId, InterCorporateLoanYear>();
        for (var entry : entries.values()) {
            var state = entry.current;
            if (state != null) {
                checkedAgainstFinal(entry, state, y);
            }
            if (state != null && state.activeInYear) {
                var loan = entry.loan;
                rows.put(
                        loan.getId(),
                        InterCorporateLoanYear.builder()
                                .openingBalance(state.openingPrincipal)
                                .principalAdvanced(state.principalAdvanced)
                                .principalRepaid(state.principalRepaid)
                                .closingBalance(state.closingPrincipal)
                                .interestRate(loan.getInterestRate())
                                .interestIncluded(state.yearInterest)
                                .interestDeductible(loan.isInterestDeductible() ? state.yearInterest : Money.ZERO)
                                .interestPaid(state.interestPaid)
                                .interestOwing(state.closingInterestOwing)
                                .deductiblePortion(deductiblePortion(entry, y, carriesOnPersonalServicesBusiness))
                                .build());
                entry.committedPrincipal = state.closingPrincipal;
                entry.committedInterestTranches = state.closingTranches;
                entry.committedClosed |= state.closedLoan;
            }
            if (events.dissolvedBy(entry.loan.getLenderId(), y) || events.dissolvedBy(entry.loan.getBorrowerId(), y)) {
                entry.committedPrincipal = Money.ZERO;
                entry.committedInterestTranches = List.of();
                entry.committedClosed = true;
            }
            entry.previous = state;
            entry.fixed = null;
            entry.current = null;
            entry.reconciled = null;
            entry.paidOtherwise = null;
            entry.priorSettled = null;
            if (!entry.closed.amounts().isEmpty() || !entry.closed.seeded().isEmpty()) {
                entry.closed = entry.closed.toBuilder()
                        .amounts(Map.of())
                        .seeded(Map.of())
                        .build();
            }
        }
        return rows;
    }

    Snapshot snapshot() {
        if (entries.isEmpty()) {
            return new Snapshot(running, Map.of());
        }
        var entrySnapshots = new LinkedHashMap<InterCorporateLoanId, EntrySnapshot>(entries.size());
        entries.forEach((id, entry) -> entrySnapshots.put(
                id,
                new EntrySnapshot(
                        entry.committedPrincipal,
                        List.copyOf(entry.committedInterestTranches),
                        entry.committedClosed,
                        entry.previous,
                        entry.closed)));
        return new Snapshot(running, entrySnapshots);
    }

    void restore(Snapshot snapshot) {
        running = snapshot.running;
        if (entries.isEmpty()) {
            return;
        }
        entries.forEach((id, entry) -> {
            var s = getRequired(snapshot.entries, id);
            entry.committedPrincipal = s.committedPrincipal;
            entry.committedInterestTranches = s.committedInterestTranches;
            entry.committedClosed = s.committedClosed;
            entry.previous = s.previous;
            entry.closed = s.closed;
            entry.current = null;
            entry.fixed = null;
            entry.reconciled = null;
            entry.paidOtherwise = null;
            entry.priorSettled = null;
        });
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final @Nullable Year running;
        private final Map<InterCorporateLoanId, EntrySnapshot> entries;
    }

    @RequiredArgsConstructor
    private static final class EntrySnapshot {
        private final Money committedPrincipal;
        private final List<InterestTranche> committedInterestTranches;
        private final boolean committedClosed;
        private final @Nullable YearState previous;
        private final Paid closed;
    }

    private Money deductiblePortion(
            LoanEntry entry, Year year, Predicate<CorporationId> carriesOnPersonalServicesBusiness) {
        var state = entry.current;
        if (state == null
                || !state.activeInYear
                || !state.yearInterest.isPositive()
                || !entry.loan.isInterestDeductible()
                || state.resolvedDeductibleFrom != DeductibleFrom.BUSINESS_INCOME) {
            return Money.ZERO;
        }
        var lenderYear = getRequired(corporations, entry.loan.getLenderId()).taxYearEndingIn(year);
        return associatedActive(entry, lenderYear, carriesOnPersonalServicesBusiness) ? state.yearInterest : Money.ZERO;
    }

    /**
     * Whether s. 129(6) reaches the loan's interest: lender and borrower associated "in any particular taxation year"
     * of the recipient, the lender's {@code lenderYear}, the borrower neither a specified investment business nor a
     * personal services business.
     */
    private boolean associatedActive(
            LoanEntry entry, TaxYear lenderYear, Predicate<CorporationId> carriesOnPersonalServicesBusiness) {
        CorporationId lenderId = entry.loan.getLenderId();
        CorporationId borrowerId = entry.loan.getBorrowerId();
        var lenderGroup = associations.groupOf(lenderId, lenderYear);
        var borrowerGroup = associations.groupOf(borrowerId, lenderYear);
        if (lenderGroup.isEmpty()
                || lenderGroup.get().isBlank()
                || borrowerGroup.isEmpty()
                || !lenderGroup.equals(borrowerGroup)) {
            return false;
        }
        Corporation borrowerCorp = getRequired(corporations, borrowerId);
        return !borrowerCorp.isSpecifiedInvestmentBusiness() && !carriesOnPersonalServicesBusiness.test(borrowerId);
    }

    /** {@code id}'s taxation year ending in the calendar year being run. */
    private TaxYear taxYear(CorporationId id) {
        var year = running;
        if (year == null) {
            throw new IllegalStateException("No calendar year is being run");
        }
        return getRequired(corporations, id).taxYearEndingIn(year);
    }

    private boolean hasOwnYearEnd(CorporationId id) {
        return getRequired(corporations, id).findTaxYearEnd().isPresent();
    }

    private @Nullable LocalDate yearEnd(CorporationId id) {
        return running == null ? null : taxYear(id).end();
    }

    /**
     * What of the loan's interest accrued in {@code taxYear}'s days, from the calendar years run that it reaches (this
     * one and the one before) and, for the taxation year that includes the start, its days before it
     * ({@link BeforeStart}), those whose deduction {@code counts} takes. A taxation year ending before the plan's start
     * takes none: it is the opening's.
     */
    private Money accruedIn(LoanEntry entry, TaxYear taxYear, Predicate<DeductibleFrom> counts) {
        if (taxYear.end().isBefore(timeline.startDate())) {
            return Money.ZERO;
        }
        Money beforeStart = entry.beforeStart != null && counts.test(entry.beforeStart.deductibleFrom())
                ? entry.beforeStart.accruedIn(taxYear)
                : Money.ZERO;
        return beforeStart
                .plus(accruedIn(entry.previous, taxYear, counts))
                .plus(accruedIn(entry.current, taxYear, counts));
    }

    private static Money accruedIn(@Nullable YearState state, TaxYear taxYear, Predicate<DeductibleFrom> counts) {
        if (state == null || !state.activeInYear || !counts.test(state.resolvedDeductibleFrom)) {
            return Money.ZERO;
        }
        return accruedThrough(state, taxYear.end())
                .minus(accruedThrough(state, taxYear.start().minusDays(1)));
    }

    /**
     * What of a calendar year's interest accrued to the end of {@code day}: none before the year, all of it (its
     * tranche) from its settlement, between them what its segments accrued to then, rounded at the cent as the year's
     * is.
     */
    private static Money accruedThrough(YearState state, LocalDate day) {
        LocalDate settled = state.settlementDate;
        if (!state.activeInYear || settled == null) {
            return Money.ZERO;
        }
        Year year = Year.from(settled);
        if (day.isBefore(year.atDay(1))) {
            return Money.ZERO;
        }
        if (!day.isBefore(settled)) {
            return state.yearInterest;
        }
        WorkingMoney accrued = WorkingMoney.ZERO;
        for (var segment : state.segments) {
            accrued = accrued.plus(segment.accruedThrough(day));
        }
        return toYearInterest(accrued, year);
    }

    /** What's owed on {@code day}, before the year's settlement: its principal, and the interest accrued and unpaid. */
    @Builder(toBuilder = true)
    private record Owed(Money principal, Money interest, Money over365Days) {}

    private static Owed owedOn(LoanEntry entry, YearState state, LocalDate day) {
        var paid = paid(state.borrowerFlows, state.lenderFlows, date -> !date.isAfter(day));
        Money principal = state.openingPrincipal.plus(paid.advanced()).minus(paid.repaid());
        Money interestPaid = paid.interest();
        Deque<InterestTranche> tranches = new ArrayDeque<>(entry.committedInterestTranches);
        payTranchesFifo(tranches, interestPaid);
        var unpaid = List.copyOf(tranches);
        return Owed.builder()
                .principal(principal)
                .interest(sumTranches(unpaid).plus(accruedThrough(state, day)))
                // s. 181.2(3)(f): owing "for more than 365 days before the end of the year", each tranche from its day;
                // what accrued this year is younger.
                .over365Days(over365Days(unpaid, day))
                .build();
    }

    /**
     * s. 12(3) includes what's received by the year end as well as what accrued to it: interest is paid only on what
     * has accrued (the years' tranches before, this year's at its settlement), so what's received by {@code yearEnd}
     * never runs ahead of what accrued by it, and what accrued is the income.
     *
     * <p>It holds for every plan, so this never throws: {@link #simulateLoan} starts its tranches from the committed
     * ones and adds the year's interest to them once, just before its settlement's payment, and every interest payment
     * is at most what the tranches hold then and comes off them ({@link Paid#of}: what's asked where its payer's run
     * hasn't reached the day, else the lesser of paid and asked): a repayment's before the settlement at most the
     * earlier years' tranches left, the settlement's (December 31, a closing settled by flows) at most them plus the
     * year's interest, a closing the borrower settles ({@code BORROWER_CLOSES}) at most {@code closingOwedInterest},
     * the same sum. So what's received before the settlement is at most the committed tranches, and by any day from it
     * at most those plus the year's interest, which is {@link #accruedThrough} from the settlement. A December 31
     * lender's year end is on or after every flow of the year, so what it has received is at most the committed
     * tranches plus the year's interest, what it compares against.
     */
    private static void requireReceivedAccrued(LoanEntry entry, YearState state, LocalDate yearEnd) {
        Money received = paid(List.of(), state.lenderFlows, date -> !date.isAfter(yearEnd))
                .interest();
        Money accrued = sumTranches(entry.committedInterestTranches).plus(accruedThrough(state, yearEnd));
        if (received.isGreaterThan(accrued)) {
            throw new IllegalStateException("Inter-corporate loan " + entry.loan.getId() + ": " + received
                    + " of interest received by " + yearEnd + ", more than the " + accrued + " accrued by then");
        }
    }

    /**
     * The loan's calendar year: its scheduled flows, each paid as {@code paid} has it, including closing settlements
     * across year ends.
     */
    @Builder
    private record ClosingPlan(ClosingMode mode, LocalDate settlementDate) {}

    private ClosingPlan resolveClosing(CorporationId lenderId, CorporationId borrowerId, Year y, LocalDate lastRunDay) {
        // Borrower uses BORROWER_CLOSES (closingLoanRepayments in finishRun) only when it closes itself before any
        // lender end in the year; earlier-death Jan 1 dissolutions (findLastDay without findClosing) have
        // closing == false in OpenCorporateYear, so they settle via MANDATORY flows on their Dec 31 last day.
        Optional<LocalDate> lenderLastDay = events.findLastDay(lenderId)
                .filter(d -> Year.from(d).equals(y))
                .map(d -> d.isAfter(lastRunDay) ? lastRunDay : d);
        Optional<LocalDate> borrowerLastDay = events.findLastDay(borrowerId)
                .filter(d -> Year.from(d).equals(y))
                .map(d -> d.isAfter(lastRunDay) ? lastRunDay : d);
        boolean borrowerClosesItself = events.findClosing(borrowerId)
                .filter(d -> Year.from(d).equals(y))
                .isPresent();

        if (borrowerClosesItself
                && (lenderLastDay.isEmpty() || !lenderLastDay.get().isBefore(borrowerLastDay.orElseThrow()))) {
            return ClosingPlan.builder()
                    .mode(ClosingMode.BORROWER_CLOSES)
                    .settlementDate(borrowerLastDay.orElseThrow())
                    .build();
        }
        if (lenderLastDay.isPresent() || borrowerLastDay.isPresent()) {
            LocalDate settlementDate = lenderLastDay.isPresent() && borrowerLastDay.isPresent()
                    ? (lenderLastDay.get().isBefore(borrowerLastDay.get())
                            ? lenderLastDay.get()
                            : borrowerLastDay.get())
                    : lenderLastDay.orElseGet(borrowerLastDay::orElseThrow);
            return ClosingPlan.builder()
                    .mode(ClosingMode.SETTLE_BY_FLOWS)
                    .settlementDate(settlementDate)
                    .build();
        }
        return ClosingPlan.builder()
                .mode(ClosingMode.NONE)
                .settlementDate(lastRunDay)
                .build();
    }

    private static Map<LocalDate, Money> scheduledAdvances(
            InterCorporateLoan loan, LocalDate yearStart, LocalDate settlementDate) {
        var advances = new TreeMap<LocalDate, Money>();
        for (var advance : loan.getAdvances()) {
            advance.findDate()
                    .filter(d -> !d.isBefore(yearStart) && !d.isAfter(settlementDate))
                    .ifPresent(d -> advances.merge(d, advance.getAmount(), Money::plus));
        }
        return advances;
    }

    private static Map<LocalDate, Money> scheduledRepayments(
            InterCorporateLoan loan, LocalDate yearStart, LocalDate settlementDate, ClosingMode closingMode) {
        var repayments = new TreeMap<LocalDate, Money>();
        for (var repayment : loan.getRepayments()) {
            LocalDate d = repayment.getDate();
            boolean inWindow = closingMode == ClosingMode.NONE
                    ? !d.isBefore(yearStart) && !d.isAfter(settlementDate)
                    : !d.isBefore(yearStart) && d.isBefore(settlementDate);
            if (inWindow) {
                repayments.merge(d, repayment.getAmount(), Money::plus);
            }
        }
        return repayments;
    }

    private YearState simulateLoan(LoanEntry entry, Year y, @Nullable LocalDate endsOn, Paid paid) {
        var loan = entry.loan;
        CorporationId lenderId = loan.getLenderId();
        CorporationId borrowerId = loan.getBorrowerId();
        if (entry.committedClosed || events.dissolvedBy(lenderId, y) || events.dissolvedBy(borrowerId, y)) {
            return YearState.INACTIVE;
        }

        LocalDate yearStart = y.atDay(1);
        LocalDate opened = timeline.startDate().isAfter(yearStart) ? timeline.startDate() : yearStart;
        LocalDate lastRunDay = endsOn != null ? endsOn.minusDays(1) : Years.lastDay(y);
        ClosingPlan closing = resolveClosing(lenderId, borrowerId, y, lastRunDay);
        LocalDate settlementDate = closing.settlementDate();

        var scheduledAdvances = scheduledAdvances(loan, yearStart, settlementDate);
        var scheduledRepayments = scheduledRepayments(loan, yearStart, settlementDate, closing.mode());

        boolean hasOpening = entry.committedPrincipal.isPositive()
                || sumTranches(entry.committedInterestTranches).isPositive();
        if (!hasOpening && scheduledAdvances.isEmpty()) {
            return YearState.INACTIVE;
        }

        Corporation borrowerCorp = getRequired(corporations, borrowerId);
        DeductibleFrom resolvedDeductibleFrom =
                loan.findDeductibleFrom().orElseGet(() -> borrowerCorp.expensesDeductibleFrom(settlementDate));

        var sim = new LoanSimulation(entry, opened, paid);
        var eventDates = new TreeSet<LocalDate>();
        eventDates.addAll(scheduledAdvances.keySet());
        eventDates.addAll(scheduledRepayments.keySet());
        for (var d : eventDates) {
            if (!d.isBefore(settlementDate)) {
                break;
            }
            sim.advanceCursor(d);
            Money adv = scheduledAdvances.get(d);
            if (adv != null && adv.isPositive()) {
                sim.applyAdvance(d, adv);
            }
            Money rep = scheduledRepayments.get(d);
            if (rep != null && rep.isPositive()) {
                sim.applyScheduledRepayment(d, rep);
            }
        }

        // Advance on settlementDate itself, if any (applied before closing/year-end interest accrual).
        Money advOnSettlement = scheduledAdvances.get(settlementDate);
        if (advOnSettlement != null && advOnSettlement.isPositive()) {
            sim.advanceCursor(settlementDate);
            sim.applyAdvance(settlementDate, advOnSettlement);
        }

        switch (closing.mode()) {
            case NONE -> sim.settleNormalYear(y, settlementDate, scheduledRepayments.get(settlementDate));
            case SETTLE_BY_FLOWS -> sim.settleByFlows(y, settlementDate);
            case BORROWER_CLOSES -> sim.settleBorrowerCloses(y, settlementDate);
        }
        return sim.toYearState(closing, resolvedDeductibleFrom);
    }

    /** Per-year simulation state for one inter-corporate loan: advances, scheduled repayments, accrual, settlement. */
    private static final class LoanSimulation {
        private final InterCorporateLoan loan;
        private final CorporationId lenderId;
        private final CorporationId borrowerId;
        private final Paid paid;
        private final Money openingPrincipal;
        private Money principal;
        private final Deque<InterestTranche> tranches;
        private LocalDate cursor;
        private WorkingMoney accrued = WorkingMoney.ZERO;
        private final List<Segment> segments = new ArrayList<>();
        private Money principalAdvanced = Money.ZERO;
        private Money principalRepaid = Money.ZERO;
        private Money interestPaidTotal = Money.ZERO;
        private Money yearInterest = Money.ZERO;
        private Money closingOwedInterest = Money.ZERO;
        private Money closingOwedPrincipal = Money.ZERO;
        private Money closingShortfall = Money.ZERO;
        private final List<CorporateFlow.InterCorporateLoanFlow> lenderFlows = new ArrayList<>();
        private final List<CorporateFlow.InterCorporateLoanFlow> borrowerFlows = new ArrayList<>();

        private LoanSimulation(LoanEntry entry, LocalDate opened, Paid paid) {
            this.loan = entry.loan;
            this.lenderId = loan.getLenderId();
            this.borrowerId = loan.getBorrowerId();
            this.paid = paid;
            this.openingPrincipal = entry.committedPrincipal;
            this.principal = entry.committedPrincipal;
            this.tranches = new ArrayDeque<>(entry.committedInterestTranches);
            this.cursor = opened;
        }

        private void advanceCursor(LocalDate toExclusive) {
            accrued = accruedTo(accrued, segments, principal, loan.getInterestRate(), cursor, toExclusive);
            if (toExclusive.isAfter(cursor)) {
                cursor = toExclusive;
            }
        }

        private void applyAdvance(LocalDate d, Money adv) {
            var askAdv = CorporateFlow.InterCorporateLoanAdvance.builder()
                    .date(d)
                    .amount(adv)
                    .corporationId(lenderId)
                    .borrowerId(borrowerId)
                    .loanId(loan.getId())
                    .build();
            lenderFlows.add(askAdv);
            Money paidAdv = paid.of(d, CorporateFlow.InterCorporateLoanFlow.Type.ADVANCE, adv);
            if (paidAdv.isPositive()) {
                borrowerFlows.add(askAdv.toBuilder().amount(paidAdv).build());
                principal = principal.plus(paidAdv);
                principalAdvanced = principalAdvanced.plus(paidAdv);
            }
        }

        private void applyScheduledRepayment(LocalDate d, Money rep) {
            Money priorRemaining = sumTranches(tranches);
            Money askTotal = rep.min(principal.plus(priorRemaining));
            Money askInterest = askTotal.min(priorRemaining);
            Money askPrincipal = askTotal.minus(askInterest).min(principal);
            if (askInterest.isPositive()) {
                payInterestFlow(d, askInterest, FlowOrigin.SCHEDULED);
            }
            if (askPrincipal.isPositive()) {
                payPrincipalFlow(d, askPrincipal, FlowOrigin.SCHEDULED);
            }
        }

        private void settleNormalYear(Year y, LocalDate settlementDate, @Nullable Money repOnSettlement) {
            Money askPrin = Money.ZERO;
            Money paidPrin = Money.ZERO;
            if (repOnSettlement != null && repOnSettlement.isPositive()) {
                advanceCursor(settlementDate);
                Money priorRemaining = sumTranches(tranches);
                Money priorFromRep = repOnSettlement.min(priorRemaining);
                askPrin = repOnSettlement.minus(priorFromRep).min(principal);
                paidPrin = paid.of(settlementDate, CorporateFlow.InterCorporateLoanFlow.Type.REPAYMENT, askPrin);
                principal = principal.minus(paidPrin);
                principalRepaid = principalRepaid.plus(paidPrin);
            }
            accrueYearEndInterest(y, settlementDate);
            Money askInt = sumTranches(tranches);
            if (askInt.isPositive()) {
                payInterestFlow(settlementDate, askInt, FlowOrigin.SCHEDULED);
            }
            if (askPrin.isPositive()) {
                var askPrinFlow = CorporateFlow.InterCorporateLoanRepayment.builder()
                        .date(settlementDate)
                        .amount(askPrin)
                        .corporationId(borrowerId)
                        .lenderId(lenderId)
                        .loanId(loan.getId())
                        .origin(FlowOrigin.SCHEDULED)
                        .build();
                borrowerFlows.add(askPrinFlow);
                if (paidPrin.isPositive()) {
                    lenderFlows.add(askPrinFlow.toBuilder().amount(paidPrin).build());
                }
            }
        }

        private void settleByFlows(Year y, LocalDate settlementDate) {
            accrueYearEndInterest(y, settlementDate);
            Money askInt = sumTranches(tranches);
            Money askPrin = principal;
            if (askInt.isPositive()) {
                payInterestFlow(settlementDate, askInt, FlowOrigin.MANDATORY);
            }
            if (askPrin.isPositive()) {
                payPrincipalFlow(settlementDate, askPrin, FlowOrigin.MANDATORY);
            }
            closingShortfall = principal.plus(sumTranches(tranches));
            principal = Money.ZERO;
            tranches.clear();
        }

        private void settleBorrowerCloses(Year y, LocalDate settlementDate) {
            // BORROWER_CLOSES: borrower pays closing settlements in finishRun (pro rata with shareholder loans);
            // once borrower settles, reconcile reads actual closing payments and delivers them to lender.
            accrueYearEndInterest(y, settlementDate);
            closingOwedInterest = sumTranches(tranches);
            closingOwedPrincipal = principal;
            if (paid.knows(settlementDate, CorporateFlow.InterCorporateLoanFlow.Type.INTEREST)) {
                Money paidInt = paid.of(
                        settlementDate, CorporateFlow.InterCorporateLoanFlow.Type.INTEREST, closingOwedInterest);
                if (paidInt.isPositive()) {
                    lenderFlows.add(CorporateFlow.InterCorporateLoanInterest.builder()
                            .date(settlementDate)
                            .amount(paidInt)
                            .corporationId(borrowerId)
                            .lenderId(lenderId)
                            .loanId(loan.getId())
                            .origin(FlowOrigin.MANDATORY)
                            .build());
                    payTranchesFifo(tranches, paidInt);
                    interestPaidTotal = interestPaidTotal.plus(paidInt);
                }
                Money paidPrin = paid.of(
                        settlementDate, CorporateFlow.InterCorporateLoanFlow.Type.REPAYMENT, closingOwedPrincipal);
                if (paidPrin.isPositive()) {
                    lenderFlows.add(CorporateFlow.InterCorporateLoanRepayment.builder()
                            .date(settlementDate)
                            .amount(paidPrin)
                            .corporationId(borrowerId)
                            .lenderId(lenderId)
                            .loanId(loan.getId())
                            .origin(FlowOrigin.MANDATORY)
                            .build());
                    principal = principal.minus(paidPrin);
                    principalRepaid = principalRepaid.plus(paidPrin);
                }
            }
            closingShortfall = principal.plus(sumTranches(tranches));
            principal = Money.ZERO;
            tranches.clear();
        }

        private void accrueYearEndInterest(Year y, LocalDate settlementDate) {
            accrued =
                    accruedTo(accrued, segments, principal, loan.getInterestRate(), cursor, settlementDate.plusDays(1));
            yearInterest = toYearInterest(accrued, y);
            if (yearInterest.isPositive()) {
                tranches.addLast(InterestTranche.builder()
                        .accruedOn(settlementDate)
                        .amount(yearInterest)
                        .build());
            }
        }

        private void payInterestFlow(LocalDate d, Money askInterest, FlowOrigin origin) {
            var askIntFlow = CorporateFlow.InterCorporateLoanInterest.builder()
                    .date(d)
                    .amount(askInterest)
                    .corporationId(borrowerId)
                    .lenderId(lenderId)
                    .loanId(loan.getId())
                    .origin(origin)
                    .build();
            borrowerFlows.add(askIntFlow);
            Money paidInt = paid.of(d, CorporateFlow.InterCorporateLoanFlow.Type.INTEREST, askInterest);
            if (paidInt.isPositive()) {
                lenderFlows.add(askIntFlow.toBuilder().amount(paidInt).build());
                payTranchesFifo(tranches, paidInt);
                interestPaidTotal = interestPaidTotal.plus(paidInt);
            }
        }

        private void payPrincipalFlow(LocalDate d, Money askPrincipal, FlowOrigin origin) {
            var askPrinFlow = CorporateFlow.InterCorporateLoanRepayment.builder()
                    .date(d)
                    .amount(askPrincipal)
                    .corporationId(borrowerId)
                    .lenderId(lenderId)
                    .loanId(loan.getId())
                    .origin(origin)
                    .build();
            borrowerFlows.add(askPrinFlow);
            Money paidPrin = paid.of(d, CorporateFlow.InterCorporateLoanFlow.Type.REPAYMENT, askPrincipal);
            if (paidPrin.isPositive()) {
                lenderFlows.add(askPrinFlow.toBuilder().amount(paidPrin).build());
                principal = principal.minus(paidPrin);
                principalRepaid = principalRepaid.plus(paidPrin);
            }
        }

        private YearState toYearState(ClosingPlan closing, DeductibleFrom resolvedDeductibleFrom) {
            boolean closedLoan = closing.mode() != ClosingMode.NONE;
            List<InterestTranche> closingTranches = closedLoan ? List.of() : List.copyOf(tranches);
            Money closingInterestOwing = sumTranches(closingTranches);
            Money otherIndebtedness = closedLoan ? Money.ZERO : over365Days(closingTranches, closing.settlementDate());
            return YearState.builder()
                    .activeInYear(true)
                    .closingMode(closing.mode())
                    .settlementDate(closing.settlementDate())
                    .closedLoan(closedLoan)
                    .openingPrincipal(openingPrincipal)
                    .principalAdvanced(principalAdvanced)
                    .principalRepaid(principalRepaid)
                    .closingPrincipal(principal)
                    .yearInterest(yearInterest)
                    .interestPaid(interestPaidTotal)
                    .closingTranches(closingTranches)
                    .closingInterestOwing(closingInterestOwing)
                    .otherIndebtedness(otherIndebtedness)
                    .closingShortfall(closingShortfall)
                    .closingOwedInterest(closingOwedInterest)
                    .closingOwedPrincipal(closingOwedPrincipal)
                    .resolvedDeductibleFrom(resolvedDeductibleFrom)
                    .lenderFlows(lenderFlows)
                    .borrowerFlows(borrowerFlows)
                    .segments(segments)
                    .build();
        }
    }

    /** {@code accrued} with the interest from {@code from} to the day before {@code toExclusive}, its segment kept. */
    private static WorkingMoney accruedTo(
            WorkingMoney accrued,
            List<Segment> segments,
            Money principal,
            Rate rate,
            LocalDate from,
            LocalDate toExclusive) {
        if (toExclusive.isAfter(from) && principal.isPositive() && rate.value().signum() > 0) {
            segments.add(Segment.builder()
                    .from(from)
                    .to(toExclusive)
                    .principal(principal)
                    .rate(rate)
                    .build());
            return accrued.plus(SimpleInterest.accrueDays(principal, rate, from, toExclusive));
        }
        return accrued;
    }

    private static Money toYearInterest(WorkingMoney accrued, Year year) {
        return SimpleInterest.forYear(accrued, year);
    }

    private static void payTranchesFifo(Deque<InterestTranche> tranches, Money paid) {
        Money remaining = paid;
        while (remaining.isPositive() && !tranches.isEmpty()) {
            var head = tranches.removeFirst();
            if (!remaining.isLessThan(head.amount())) {
                remaining = remaining.minus(head.amount());
            } else {
                tranches.addFirst(
                        head.toBuilder().amount(head.amount().minus(remaining)).build());
                remaining = Money.ZERO;
            }
        }
    }

    private static Money sumTranches(Deque<InterestTranche> tranches) {
        Money total = Money.ZERO;
        for (var t : tranches) {
            total = total.plus(t.amount());
        }
        return total;
    }

    private static Money sumTranches(List<InterestTranche> tranches) {
        Money total = Money.ZERO;
        for (var t : tranches) {
            total = total.plus(t.amount());
        }
        return total;
    }

    private static Money over365Days(List<InterestTranche> tranches, LocalDate asOfDate) {
        Money total = Money.ZERO;
        for (var t : tranches) {
            if (ChronoUnit.DAYS.between(t.accruedOn(), asOfDate) > LINE_111_DAYS) {
                total = total.plus(t.amount());
            }
        }
        return total;
    }
}
