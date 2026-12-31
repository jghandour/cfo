package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.RequiredArgsConstructor;

/**
 * What the plan's trusts pay the corporations of the dividends they receive, by the day paid: a trust's
 * taxation year is the calendar year (ITA s. 249(1)(c)), so each calendar year a cohort's years touch is decided on
 * all its receipts.
 */
final class TrustPayoutsByDate {
    private final List<Corporation> corporations;
    private final Timeline timeline;
    private final Map<CorporationId, CorporationState> states;
    private final LastRunPools elections;
    private final TrustPayoutsToCorporations trustPayouts;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;

    /**
     * Where a year ends on another day than December 31: the dividends the taxation years closed paid the trusts,
     * by the trust's taxation year they're dated in (the calendar year, s. 249(1)(c)), which a later close's
     * payouts of that year are decided with (a June 30 payer's January to June with its next year's July to
     * December). Final: a closed year takes nothing more.
     */
    private final Map<TaxYear, List<TrustReceipt>> closedTrustReceipts = new HashMap<>();

    /**
     * Where a year ends on another day than December 31: the trusts' payouts whose cash was taken by a closed
     * taxation year, by the trust's taxation year, checked against later receipts (M7b).
     */
    private final Map<TaxYear, List<TrustPayout>> frozenTrustCash = new HashMap<>();

    /**
     * Where a year ends on another day than December 31: the trusts' payouts whose designated income was taken by
     * a closed taxation year, by the trust's taxation year, checked against later receipts (M7b).
     */
    private final Map<TaxYear, List<TrustPayout>> frozenTrustIncome = new HashMap<>();

    TrustPayoutsByDate(SimulationBooks books, TaxationYears taxationYears, OpenYears yearsOpen) {
        this.corporations = books.corporations();
        this.timeline = books.timeline();
        this.states = books.states();
        this.elections = books.elections();
        this.trustPayouts = books.trustPayouts();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
    }

    /**
     * What the trusts pay the corporations of the dividends the round's runs paid them (TrustPayoutsToCorporations,
     * their T3s'), each beneficiary given its own as it runs again (CorporateFlow.FromTrust): its income of the
     * dividend's type, the rest NON_TAXABLE. Payers first, and none receiving its payers' dividends back
     * (DividendsThroughTrusts), so the round after the payers settle agrees. Returns how far they moved.
     */
    Money receiveTrustPayouts(
            List<Corporation> order, Map<CorporationId, OpenCorporateYear> open, Counterparties counterparties) {
        if (!trustPayouts.paysAny()) {
            return Money.ZERO;
        }
        var flows = trustPayoutsByDate(order, open, receivedFrom(order, counterparties), counterparties, false);
        Money changed = Money.ZERO;
        for (var c : order) {
            changed = changed.max(
                    getRequired(open, c.getId()).receiveTrustPayouts(flows.getOrDefault(c.getId(), List.of())));
        }
        return changed;
    }

    /** A trust's taxation year: the calendar year (ITA s. 249(1)(c)). */
    private static TaxYear taxationYear(Year calendarYear) {
        return TaxYear.calendar(calendarYear);
    }

    /** The dividends the cohort's runs paid the trusts, each payer's of a type on a day one receipt. */
    private static List<TrustReceipt> receivedFrom(List<Corporation> order, Counterparties counterparties) {
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        for (var c : order) {
            addReceipts(amounts, c.getId(), counterparties.booked(c.getId()));
        }
        return receipts(amounts);
    }

    /** Adds the payer's own dividends to trusts among the flows, by trust, day and type. */
    private static void addReceipts(
            Map<TrustReceipt, Money> amounts, CorporationId payerId, List<? extends CorporateFlow> flows) {
        for (var flow : flows) {
            var trust = flow.findTrust();
            var type = flow.character().findDividendType();
            if (trust.isEmpty() || type.isEmpty() || !flow.corporationId().equals(payerId)) {
                continue;
            }
            var key = TrustReceipt.builder()
                    .trustId(trust.get())
                    .payerId(payerId)
                    .date(flow.date())
                    .type(type.get())
                    .amount(Money.ZERO)
                    .build();
            amounts.merge(key, flow.amount(), Money::plus);
        }
    }

    private static List<TrustReceipt> receipts(Map<TrustReceipt, Money> amounts) {
        var received = new ArrayList<TrustReceipt>(amounts.size());
        amounts.forEach(
                (key, amount) -> received.add(key.toBuilder().amount(amount).build()));
        return received;
    }

    /**
     * Where a year ends on another day than December 31, what the trusts pay each of the cohort's members in its
     * open taxation year, by the day paid: each trust's taxation year is the calendar year (s. 249(1)(c)), so the
     * payouts of each calendar year the members' years touch are decided on all its receipts (the T3's): those the
     * years closed paid it ({@link #closedTrustReceipts}), the cohort's own as its runs book them, and external
     * receipts from payers/years outside the cohort ({@code counterparties.externalTrustReceipts}: open payers'
     * runs and settled receipts from the last run, P1 & M7b).
     *
     * <p>Under s. 104(13)(a) and s. 104(19), a beneficiary includes a trust's income/designated dividend in its
     * taxation year in which the trust's calendar year ends ({@code t-12-31}): if the payout arrives in a taxation
     * year ending before {@code t-12-31}, that earlier year books only the cash ({@code FromTrust.cashOnly}) and
     * the next taxation year holding {@code t-12-31} includes the designated income on {@code t-12-31} with zero
     * cash ({@code FromTrust.incomeOnTrustYearEnd}).
     *
     * <p>At the cohort's close ({@code closing}), any payout of an already-closed taxation year that moved once
     * later receipts became known is recorded in {@code elections} ({@code trustPayoutsMoved} and
     * {@code settledTrustReceipts}) so {@code PaymentRounds} reruns from the full calendar year's receipts (M7b).
     */
    private Map<CorporationId, List<CorporateFlow>> trustPayoutsByDate(
            List<Corporation> order,
            Map<CorporationId, OpenCorporateYear> open,
            List<TrustReceipt> received,
            Counterparties counterparties,
            boolean closing) {
        var trustYears = new TreeSet<Year>();
        for (var c : order) {
            var taxYear = getRequired(open, c.getId()).taxYear();
            for (var t = Year.from(taxYear.start()); !t.isAfter(Year.from(taxYear.end())); t = t.plusYears(1)) {
                trustYears.add(t);
            }
        }
        var flows = new LinkedHashMap<CorporationId, List<CorporateFlow>>();
        for (var t : trustYears) {
            var trustYear = taxationYear(t);
            var ofYear = new ArrayList<>(closedTrustReceipts.getOrDefault(trustYear, List.of()));
            for (var r : received) {
                if (trustYear.contains(r.date())) {
                    ofYear.add(r);
                }
            }
            ofYear.addAll(counterparties.externalTrustReceipts(trustYear));
            var frozenCash = frozenTrustCash.getOrDefault(trustYear, List.of());
            var frozenIncome = frozenTrustIncome.getOrDefault(trustYear, List.of());
            if (ofYear.isEmpty()
                    && frozenCash.isEmpty()
                    && frozenIncome.isEmpty()
                    && elections.trustReceipts(t).isEmpty()) {
                continue;
            }
            var decided = ofYear.isEmpty() ? List.<TrustPayout>of() : trustPayouts.paid(t, ofYear);
            var takenCash = new ArrayList<TrustPayout>();
            var takenIncome = new ArrayList<TrustPayout>();
            LocalDate trustYearEnd = trustYear.end();
            Money moved = Money.ZERO;
            for (var payout : decided) {
                var id = payout.personId().findCorporation().orElseThrow();
                var year = open.get(id);
                boolean hasIncome = payout.beneficiarys()
                        && !payout.notDesignated()
                        && payout.income().isPositive();
                boolean cashInOpen = year != null && year.taxYear().contains(payout.date());
                boolean incomeInOpen = year != null && year.taxYear().contains(trustYearEnd);
                if (cashInOpen && incomeInOpen) {
                    flows.computeIfAbsent(id, _ -> new ArrayList<>()).addAll(CorporateFlow.FromTrust.of(payout));
                    takenCash.add(payout);
                    if (hasIncome) {
                        takenIncome.add(payout);
                    }
                } else if (cashInOpen) {
                    // Cash arrives in a taxation year ending before the trust's December 31: cash alone now,
                    // designated income included on trustYearEnd in the next taxation year (s. 104(13)(a), (19)).
                    flows.computeIfAbsent(id, _ -> new ArrayList<>()).addAll(CorporateFlow.FromTrust.cashOnly(payout));
                    takenCash.add(payout);
                } else if (incomeInOpen) {
                    if (hasIncome) {
                        flows.computeIfAbsent(id, _ -> new ArrayList<>())
                                .add(CorporateFlow.FromTrust.incomeOnTrustYearEnd(payout, trustYearEnd));
                        takenIncome.add(payout);
                    }
                    if (closing
                            && getRequired(states, id).closedContaining(payout.date()) != null
                            && !frozenCash.contains(payout)) {
                        moved = moved.plus(payout.amount().max(Money.CENT));
                    }
                } else if (closing) {
                    var state = getRequired(states, id);
                    if (state.closedContaining(payout.date()) != null && !frozenCash.contains(payout)) {
                        moved = moved.plus(payout.amount().max(Money.CENT));
                    }
                    if (hasIncome && state.closedContaining(trustYearEnd) != null && !frozenIncome.contains(payout)) {
                        moved = moved.plus(payout.income().max(Money.CENT));
                    }
                }
            }
            if (closing) {
                for (var was : frozenCash) {
                    if (!decided.contains(was)) {
                        moved = moved.plus(was.amount().max(Money.CENT));
                    }
                }
                for (var was : frozenIncome) {
                    if (!decided.contains(was)) {
                        moved = moved.plus(was.income().max(Money.CENT));
                    }
                }
                elections.settledTrustReceipts(t, ofYear);
                if (moved.isPositive()) {
                    elections.trustPayoutsMoved(t, moved);
                }
                if (!takenCash.isEmpty()) {
                    frozenTrustCash
                            .computeIfAbsent(trustYear, _ -> new ArrayList<>())
                            .addAll(takenCash);
                }
                if (!takenIncome.isEmpty()) {
                    frozenTrustIncome
                            .computeIfAbsent(trustYear, _ -> new ArrayList<>())
                            .addAll(takenIncome);
                }
            }
        }
        return flows;
    }

    /**
     * The cohort's years closing where a year ends on another day than December 31: the trusts' payouts its members
     * took checked and frozen ({@link #trustPayoutsByDate}), and the dividends its years paid the trusts kept by
     * the calendar year they're dated in, for the closes to come. A close in {@code y} reads no trust's year
     * before the one before it.
     */
    void closeTrustPayouts(
            Year y,
            List<Corporation> order,
            Map<CorporationId, OpenCorporateYear> open,
            Counterparties counterparties) {
        var received = receivedFrom(order, counterparties);
        trustPayoutsByDate(order, open, received, counterparties, true);
        for (var r : received) {
            closedTrustReceipts
                    .computeIfAbsent(taxationYear(Year.from(r.date())), _ -> new ArrayList<>())
                    .add(r);
        }
        var read = taxationYear(y.minusYears(1)).start();
        closedTrustReceipts.keySet().removeIf(t -> t.end().isBefore(read));
        frozenTrustCash.keySet().removeIf(t -> t.end().isBefore(read));
        frozenTrustIncome.keySet().removeIf(t -> t.end().isBefore(read));
    }

    /**
     * In step, the household's year ended with these years open past it (a June 30 year's July to December): what
     * the trusts pay each of them of the calendar year's dividends dated in it, and any earlier-year payout's
     * income included on the trust's December 31 (s. 104(13)(a), (19)), for its runs to go on day by day with the
     * cash and for the December 31 valuation.
     *
     * @param flows the household year's flows
     */
    List<CorporateFlow.Scheduled> trustPayoutsCarried(Year y, List<CorporateFlow.Scheduled> flows) {
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        yearsOpen.forEach((id, year) -> addReceipts(amounts, id, TaxationYears.datedIn(year.taxYear(), flows)));
        var trustYear = taxationYear(y);
        var received = new ArrayList<>(closedTrustReceipts.getOrDefault(trustYear, List.of()));
        received.addAll(receipts(amounts));
        var payouts = new ArrayList<CorporateFlow.Scheduled>();
        LocalDate trustYearEnd = trustYear.end();
        if (!received.isEmpty()) {
            for (var payout : trustPayouts.paid(y, received)) {
                var year = yearsOpen.find(payout.personId().findCorporation().orElseThrow());
                if (year == null) {
                    continue;
                }
                if (year.taxYear().contains(payout.date())) {
                    payouts.addAll(CorporateFlow.FromTrust.of(payout));
                } else if (!payout.date().isAfter(trustYearEnd)
                        && year.taxYear().contains(trustYearEnd)
                        && payout.beneficiarys()
                        && !payout.notDesignated()
                        && payout.income().isPositive()) {
                    payouts.add(CorporateFlow.FromTrust.incomeOnTrustYearEnd(payout, trustYearEnd));
                }
            }
        }
        return payouts;
    }

    /**
     * A year's flows as its close takes them where a year ends on another day than December 31: none of the
     * trusts' payouts given it to go day by day (the household's before a day, LockstepFunding.fromTrusts, and
     * those carried to it, {@link #trustPayoutsCarried}), which the rounds decide.
     */
    static List<CorporateFlow.Scheduled> withoutTrustPayouts(List<CorporateFlow.Scheduled> flows) {
        for (int i = 0; i < flows.size(); i++) {
            if (flows.get(i) instanceof CorporateFlow.FromTrust) {
                return flows.stream()
                        .filter(f -> !(f instanceof CorporateFlow.FromTrust))
                        .toList();
            }
        }
        return flows;
    }

    /** TrustPayer figures of every already-closed taxation year of corporations paying trusts. */
    Map<CorporationId, Map<TaxYear, Counterparties.TrustPayer>> closedTrustPayers() {
        var payers = new LinkedHashMap<CorporationId, Map<TaxYear, Counterparties.TrustPayer>>();
        for (var c : corporations) {
            var id = c.getId();
            if (trustPayouts.reachedFrom(id).isEmpty()) {
                continue;
            }
            var byYear = new LinkedHashMap<TaxYear, Counterparties.TrustPayer>();
            for (var closed : getRequired(states, id).closedYears()) {
                var assessed = closed.assessed();
                byYear.put(
                        closed.taxYear(),
                        Counterparties.TrustPayer.builder()
                                .payer(PayerYear.of(assessed)
                                        .withTaxYearEnd(closed.taxYear().end()))
                                .openingSafeIncome(
                                        assessed.safeIncomeOnHand() == null
                                                ? null
                                                : assessed.safeIncomeOnHand().opening())
                                .build());
            }
            if (!byYear.isEmpty()) {
                payers.put(id, byYear);
            }
        }
        return payers;
    }

    /**
     * Populates {@code trustPayers} (closed and open taxation years of payers paying trusts, for Schedule 3 column
     * D, s. 186(1)(b), s. 55(2)) and {@code externalTrustReceipts} (trust receipts in calendar years touched by
     * {@code open} from payers or taxation years outside this cohort, using last-run settled receipts when
     * available or open payer runs via {@link OpenYears#runThrough}).
     */
    void gatherTrustAcross(
            Year y,
            List<Corporation> cohort,
            Map<CorporationId, OpenCorporateYear> open,
            List<CorporateFlow.Scheduled> flows,
            Map<CorporationId, Map<TaxYear, Counterparties.TrustPayer>> trustPayers,
            Map<TaxYear, List<TrustReceipt>> externalTrustReceipts) {
        var trustYears = new TreeSet<Year>();
        for (var c : cohort) {
            var taxYear = getRequired(open, c.getId()).taxYear();
            for (var t = Year.from(taxYear.start()); !t.isAfter(Year.from(taxYear.end())); t = t.plusYears(1)) {
                trustYears.add(t);
            }
        }
        LocalDate planLast = Years.lastDay(timeline.getLastYear());
        var receiptsByYear = new LinkedHashMap<Year, List<TrustReceipt>>();
        for (var payer : corporations) {
            var payerId = payer.getId();
            if (trustPayouts.reachedFrom(payerId).isEmpty()) {
                continue;
            }
            var state = getRequired(states, payerId);
            var byYear = new LinkedHashMap<TaxYear, Counterparties.TrustPayer>();
            for (var closed : state.closedYears()) {
                var assessed = closed.assessed();
                byYear.put(
                        closed.taxYear(),
                        Counterparties.TrustPayer.builder()
                                .payer(PayerYear.of(assessed)
                                        .withTaxYearEnd(closed.taxYear().end()))
                                .openingSafeIncome(
                                        assessed.safeIncomeOnHand() == null
                                                ? null
                                                : assessed.safeIncomeOnHand().opening())
                                .build());
            }
            var openInCohort = open.get(payerId);
            var lastClosed = state.lastClosed();
            if (lastClosed != null
                    && !state.closes().isAfter(lastClosed.taxYear().end())) {
                if (!byYear.isEmpty()) {
                    trustPayers.put(payerId, byYear);
                }
                continue;
            }
            var currentOpenYear = taxationYears.filedTaxYear(
                    payerId,
                    lastClosed == null
                            ? payer.taxYearContaining(timeline.startDate())
                            : payer.taxYearAfter(lastClosed.taxYear()));
            // Any not-yet-closed taxation year of this payer overlapping a trust calendar year in trustYears.
            var candidateYears = new LinkedHashSet<TaxYear>();
            for (var t : trustYears) {
                for (var endY : List.of(t, t.plusYears(1))) {
                    var ty = taxationYears.filedTaxYear(payerId, payer.taxYearEndingIn(endY));
                    if (!ty.end().isBefore(t.atDay(1))
                            && !ty.start().isAfter(Years.lastDay(t))
                            && !ty.end().isBefore(timeline.startDate())
                            && !state.closes().isBefore(ty.start())
                            && !byYear.containsKey(ty)
                            && state.closedContaining(ty.start()) == null
                            && (openInCohort == null || !openInCohort.taxYear().equals(ty))) {
                        candidateYears.add(ty);
                    }
                }
                if (!currentOpenYear.end().isBefore(t.atDay(1))
                        && !currentOpenYear.start().isAfter(Years.lastDay(t))
                        && !currentOpenYear.end().isBefore(timeline.startDate())
                        && !state.closes().isBefore(currentOpenYear.start())
                        && !byYear.containsKey(currentOpenYear)
                        && state.closedContaining(currentOpenYear.start()) == null
                        && (openInCohort == null || !openInCohort.taxYear().equals(currentOpenYear))) {
                    candidateYears.add(currentOpenYear);
                }
            }
            for (var ty : candidateYears) {
                boolean neverClosesInPlan = ty.end().isAfter(planLast);
                boolean isCurrentOpen = openInCohort == null
                        && ty.equals(currentOpenYear)
                        && !ty.start().isAfter(Years.lastDay(y));
                var tyReceipts = new ArrayList<TrustReceipt>();
                var missingTrustYears = new HashSet<Year>();
                for (var t : trustYears) {
                    if (ty.end().isBefore(t.atDay(1)) || ty.start().isAfter(Years.lastDay(t))) {
                        continue;
                    }
                    var settled = neverClosesInPlan ? List.<TrustReceipt>of() : elections.trustReceipts(t);
                    if (!settled.isEmpty()) {
                        for (var r : settled) {
                            if (payerId.equals(r.payerId())
                                    && ty.contains(r.date())
                                    && state.closedContaining(r.date()) == null) {
                                tyReceipts.add(r);
                                receiptsByYear
                                        .computeIfAbsent(t, _ -> new ArrayList<>())
                                        .add(r);
                            }
                        }
                    } else {
                        missingTrustYears.add(t);
                    }
                }
                var lastRun = elections.tax(payerId, ty);
                List<CorporateFlow> runFlows = List.of();
                // Only runThrough the payer's currently open taxation year (its prior year already closed), never
                // a future taxation year whose prior year hasn't closed yet; future years settle via elections.
                if (isCurrentOpen && (!missingTrustYears.isEmpty() || lastRun == null)) {
                    LocalDate through = ty.end().isBefore(Years.lastDay(y)) ? ty.end() : Years.lastDay(y);
                    var run = yearsOpen.runThrough(payer, ty, through, flows);
                    runFlows = run.booked().flows();
                    if (!missingTrustYears.isEmpty()) {
                        var amounts = new LinkedHashMap<TrustReceipt, Money>();
                        addReceipts(amounts, payerId, runFlows);
                        for (var r : receipts(amounts)) {
                            Year rt = Year.from(r.date());
                            if (missingTrustYears.contains(rt) && ty.contains(r.date())) {
                                tyReceipts.add(r);
                                receiptsByYear
                                        .computeIfAbsent(rt, _ -> new ArrayList<>())
                                        .add(r);
                            }
                        }
                    }
                }
                if (lastRun != null) {
                    byYear.put(
                            ty,
                            Counterparties.TrustPayer.builder()
                                    .payer(PayerYear.of(lastRun).withTaxYearEnd(ty.end()))
                                    .openingSafeIncome(
                                            lastRun.safeIncomeOnHand() == null
                                                    ? null
                                                    : lastRun.safeIncomeOnHand().opening())
                                    .build());
                } else if (!tyReceipts.isEmpty()) {
                    Money trustTaxable = tyReceipts.stream()
                            .filter(r -> r.type() != DividendType.CAPITAL)
                            .map(TrustReceipt::amount)
                            .collect(Money.summing());
                    Money trustEligible = tyReceipts.stream()
                            .filter(r -> r.type() == DividendType.ELIGIBLE)
                            .map(TrustReceipt::amount)
                            .collect(Money.summing());
                    Money taxablePaid =
                            AcrossYearEnds.taxableDividendsOf(runFlows, payerId).max(trustTaxable);
                    Money eligiblePaid = AcrossYearEnds.eligibleDividendsOf(runFlows, payerId)
                            .max(trustEligible);
                    byYear.put(
                            ty,
                            Counterparties.TrustPayer.builder()
                                    .payer(PayerYear.builder()
                                            .taxYearEnd(ty.end())
                                            .taxableDividendsPaid(taxablePaid)
                                            .eligibleDividendsPaid(eligiblePaid)
                                            .eligibleDividendRefund(Money.ZERO)
                                            .nonEligibleDividendRefund(Money.ZERO)
                                            .additionalNonEligibleDividendRefund(Money.ZERO)
                                            .build())
                                    .openingSafeIncome(state.safeIncomeOnHand())
                                    .build());
                }
            }
            if (!byYear.isEmpty()) {
                trustPayers.put(payerId, byYear);
            }
        }
        // Also include any settled receipts from the last run not already covered above (e.g. a later taxation
        // year of a member of this cohort in the same trust calendar year, M7b).
        for (var t : trustYears) {
            var settled = elections.trustReceipts(t);
            if (settled.isEmpty()) {
                continue;
            }
            var list = receiptsByYear.computeIfAbsent(t, _ -> new ArrayList<>());
            for (var r : settled) {
                if (getRequired(states, r.payerId()).closedContaining(r.date()) != null) {
                    continue;
                }
                var inOpen = open.get(r.payerId());
                if (inOpen != null && inOpen.taxYear().contains(r.date())) {
                    continue;
                }
                if (taxationYears
                        .getCorporation(r.payerId())
                        .taxYearContaining(r.date())
                        .end()
                        .isAfter(planLast)) {
                    continue;
                }
                if (!list.contains(r)) {
                    list.add(r);
                }
            }
        }
        receiptsByYear.forEach((t, list) -> {
            if (!list.isEmpty()) {
                externalTrustReceipts.put(taxationYear(t), List.copyOf(list));
            }
        });
    }

    Snapshot snapshot() {
        return new Snapshot(
                copyListMap(closedTrustReceipts), copyListMap(frozenTrustCash), copyListMap(frozenTrustIncome));
    }

    void restore(Snapshot snapshot) {
        restoreListMap(closedTrustReceipts, snapshot.closedTrustReceipts);
        restoreListMap(frozenTrustCash, snapshot.frozenTrustCash);
        restoreListMap(frozenTrustIncome, snapshot.frozenTrustIncome);
    }

    private static <V> Map<TaxYear, List<V>> copyListMap(Map<TaxYear, List<V>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<TaxYear, List<V>>(source.size());
        source.forEach((ty, list) -> copy.put(ty, new ArrayList<>(list)));
        return copy;
    }

    private static <V> void restoreListMap(Map<TaxYear, List<V>> target, Map<TaxYear, List<V>> snapshot) {
        target.clear();
        snapshot.forEach((ty, list) -> target.put(ty, new ArrayList<>(list)));
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<TaxYear, List<TrustReceipt>> closedTrustReceipts;
        private final Map<TaxYear, List<TrustPayout>> frozenTrustCash;
        private final Map<TaxYear, List<TrustPayout>> frozenTrustIncome;
    }
}
