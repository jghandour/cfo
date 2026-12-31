package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.model.DividendsThroughTrusts;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.funding.TrustPaying;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * What each trust pays in one round of the plan, as its T3 decides it (TrustPayouts.decided): the year's receipts
 * known as it starts, this round's funding receipts through the day, and the last round's for the rest of the year, so
 * s. 74.3 weighs the year with no rates; at the rounds' fixed point the receipts are the T3's.
 */
public final class RoundTrustPaying implements TrustPaying, TrustPayoutsToCorporations {

    private static final Comparator<TrustReceipt> ORDER = Comparator.comparing(TrustReceipt::date)
            .thenComparing(r -> r.payerId().value())
            .thenComparing(TrustReceipt::type);

    private final DatedPlan plan;
    private final Map<CorporationId, TosiFree> free;
    private final TrustAttributions attributions;
    /** Each year's receipts known as it starts, set before its funding is drawn. */
    private final Function<Year, List<TrustReceipt>> known;
    /** Each year's funding receipts as the last round drew them. */
    private final Function<Year, List<TrustReceipt>> lastRound;

    /** The year's payouts by trust, on its receipts: dropped when another year is asked for. */
    private final Map<TrustId, Map<SortedMap<TrustReceipt, Money>, List<TrustPayout>>> memo = new HashMap<>();

    private Year memoYear = Year.of(0);

    private final DividendsThroughTrusts throughTrusts;
    private final boolean paysAny;

    RoundTrustPaying(
            DatedPlan plan,
            Map<CorporationId, TosiFree> free,
            TrustAttributions attributions,
            Function<Year, List<TrustReceipt>> known,
            Function<Year, List<TrustReceipt>> lastRound) {
        this.plan = plan;
        this.free = free;
        this.attributions = attributions;
        this.known = known;
        this.lastRound = lastRound;
        this.throughTrusts = plan.dividendsThroughTrusts();
        this.paysAny = throughTrusts.any();
    }

    @Override
    public List<TrustPayout> paid(TrustId trustId, LocalDate through, List<TrustReceipt> funding) {
        Year year = Year.from(through);
        var payouts = decided(trustId, year, funding(trustId, through, funding, year));
        // Paid only of what it has received by then.
        var received = new HashSet<TrustReceipt>();
        Stream.concat(known.apply(year).stream(), funding.stream())
                .filter(r -> r.trustId().equals(trustId) && !r.date().isAfter(through))
                .forEach(r -> received.add(r.key()));
        return payouts.stream().filter(p -> received.contains(p.receiptKey())).toList();
    }

    /**
     * Decided on these receipts alone, each trust's grouped as TrustPayouts.decided takes them: never through
     * {@link #decided}, which merges the year's known receipts into what it's given (already among the corporations'
     * booked receipts, they'd count twice).
     */
    @Override
    public List<TrustPayout> paid(Year year, List<TrustReceipt> received) {
        var payouts = new ArrayList<TrustPayout>();
        for (var trust : plan.request().getTrusts()) {
            if (trust.getBeneficiaries().stream()
                    .noneMatch(b -> b.getBeneficiaryId().findCorporation().isPresent())) {
                continue;
            }
            var receipts = new TreeMap<TrustReceipt, Money>(ORDER);
            received.stream()
                    .filter(r -> r.trustId().equals(trust.getId())
                            && Year.from(r.date()).equals(year))
                    .forEach(r -> receipts.merge(r.key(), r.amount(), Money::plus));
            if (receipts.isEmpty()) {
                continue;
            }
            var all = new ArrayList<TrustReceipt>();
            receipts.forEach(
                    (key, amount) -> all.add(key.toBuilder().amount(amount).build()));
            TrustPayouts.decided(trust, year, all, plan, free, attributions).payouts().stream()
                    .filter(TrustPayout::toCorporation)
                    .forEach(payouts::add);
        }
        return payouts;
    }

    @Override
    public List<TrustPayout> paidThrough(LocalDate through, List<TrustReceipt> funding) {
        var payouts = new ArrayList<TrustPayout>();
        for (var trust : plan.request().getTrusts()) {
            if (trust.getBeneficiaries().stream()
                    .anyMatch(b -> b.getBeneficiaryId().findCorporation().isPresent())) {
                paid(trust.getId(), through, funding).stream()
                        .filter(TrustPayout::toCorporation)
                        .forEach(payouts::add);
            }
        }
        return payouts;
    }

    @Override
    public boolean paysAny() {
        return paysAny;
    }

    @Override
    public Set<CorporationId> reachedFrom(CorporationId payerId) {
        return throughTrusts.throughTrusts(payerId);
    }

    /** The trust's payouts of the whole year as this round starts it: its known receipts and the last round's funding. */
    public List<TrustPayout> ofYear(TrustId trustId, Year year) {
        var receipts = new TreeMap<TrustReceipt, Money>(ORDER);
        lastRound.apply(year).stream()
                .filter(r -> r.trustId().equals(trustId))
                .forEach(r -> receipts.merge(r.key(), r.amount(), Money::plus));
        return decided(trustId, year, receipts);
    }

    /**
     * The trust's funding receipts of the year: this round's through the day, and the last round's after it. None of
     * the last round's of the day: a day's payment is sized on what it has received that day, so the day's later draws
     * only add to it (the interest kept back alike out of more) and its cash never falls.
     */
    private SortedMap<TrustReceipt, Money> funding(
            TrustId trustId, LocalDate through, List<TrustReceipt> funding, Year year) {
        var receipts = new TreeMap<TrustReceipt, Money>(ORDER);
        funding.stream()
                .filter(r -> r.trustId().equals(trustId) && !r.date().isAfter(through))
                .forEach(r -> receipts.merge(r.key(), r.amount(), Money::plus));
        for (var r : lastRound.apply(year)) {
            if (r.trustId().equals(trustId) && r.date().isAfter(through)) {
                receipts.merge(r.key(), r.amount(), Money::plus);
            }
        }
        return receipts;
    }

    /**
     * Decided on the year's receipts, each payer's of a type on a day one receipt (its known part and the funding's
     * together), memoized for the round.
     */
    private List<TrustPayout> decided(TrustId trustId, Year year, SortedMap<TrustReceipt, Money> funding) {
        if (!year.equals(memoYear)) {
            memo.clear();
            memoYear = year;
        }
        var receipts = new TreeMap<TrustReceipt, Money>(funding);
        known.apply(year).stream()
                .filter(r -> r.trustId().equals(trustId))
                .forEach(r -> receipts.merge(r.key(), r.amount(), Money::plus));
        return memo.computeIfAbsent(trustId, _ -> new HashMap<>()).computeIfAbsent(receipts, r -> {
            var trust = plan.request().getTrusts().stream()
                    .filter(t -> t.getId().equals(trustId))
                    .findFirst()
                    .orElseThrow();
            var all = new ArrayList<TrustReceipt>();
            r.forEach((key, amount) -> all.add(key.toBuilder().amount(amount).build()));
            return TrustPayouts.decided(trust, year, all, plan, free, attributions)
                    .payouts();
        });
    }
}
