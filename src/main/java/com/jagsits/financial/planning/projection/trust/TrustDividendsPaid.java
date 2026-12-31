package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.projection.PlanRun;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * What the trusts were paid of the dividends declared to them, found by running the plan: a payer that couldn't pay
 * all of one pays what it can (its corporations statute's solvency test), and a trust pays out only what it received,
 * so the plan runs again with each declared dividend's payouts decided on what was paid of it, the T1s' and the T3's
 * slips then the same. A trust's payouts are decided on the year's receipts (TrustPaying), the funding's among them,
 * which are drawn as the year runs (the interest it keeps back, s. 74.3's year): the round's funding dividends to the
 * trusts are kept for the next round's payouts, and the plan runs again while they change.
 */
public final class TrustDividendsPaid {

    private final Map<TrustReceipt, Money> declared = new HashMap<>();
    private final Map<TrustReceipt, Money> paid = new HashMap<>();
    /** The plan's trusts: the funding's dividends to any of them are kept for the next round's payouts. */
    private final Set<TrustId> trusts;
    /** The last round's funding dividends to the trusts: what they received past those declared, by payer, day, type. */
    private Map<TrustReceipt, Money> funding = Map.of();

    public TrustDividendsPaid(List<Trust> trusts) {
        this.trusts = trusts.stream().map(Trust::getId).collect(Collectors.toSet());
    }

    private TrustDividendsPaid(Set<TrustId> trusts) {
        this.trusts = Set.copyOf(trusts);
    }

    public TrustDividendsPaid copy() {
        var out = new TrustDividendsPaid(trusts);
        out.declared.putAll(declared);
        out.paid.putAll(paid);
        out.funding = funding;
        return out;
    }

    /** The funding's dividends to the trusts that year, as the last round paid them. */
    public List<TrustReceipt> funding(Year year) {
        if (funding.isEmpty()) {
            return List.of();
        }
        return funding.entrySet().stream()
                .filter(e -> Year.from(e.getKey().date()).equals(year))
                .map(e -> e.getKey().toBuilder().amount(e.getValue()).build())
                .toList();
    }

    /**
     * The trust's dividends the year's run paid it, taken together by payer, day and type: one receipt each, those
     * declared as the year started and the funding's draws alike.
     */
    List<TrustReceipt> ofYear(TrustId trustId, Year year, List<CorporationsYear> years) {
        return TrustPayouts.received(TrustPayouts.booked(year, years)).stream()
                .filter(r -> r.trustId().equals(trustId))
                .toList();
    }

    /** The dividends declared to the trusts, each as far as the last round paid it. */
    public List<TrustReceipt> asPaid(List<? extends CorporateFlow> flows) {
        return TrustPayouts.received(flows).stream()
                .map(r -> {
                    declared.put(r.key(), r.amount());
                    Money cap = paid.get(r.key());
                    return cap == null
                            ? r
                            : r.toBuilder().amount(r.amount().min(cap)).build();
                })
                .toList();
    }

    /** What the round paid of each dividend declared to a trust, against what its payouts were decided on. */
    public RoundChange recap(PlanRun run) {
        if (declared.isEmpty() && trusts.isEmpty()) {
            return RoundChange.NONE;
        }
        var years = run.corporations();
        var booked = new HashMap<TrustReceipt, Money>();
        // As the household's rounds decided its payouts on them: a part its payer retyped since as it was paid.
        TrustPayouts.asDecided(TrustPayouts.received(TrustPayouts.booked(years)), years)
                .forEach(r -> booked.put(r.key(), r.amount()));
        var change = RoundChange.NONE;
        if (!trusts.isEmpty()) {
            var drawn = new HashMap<TrustReceipt, Money>();
            booked.forEach((key, amount) -> {
                Money past = amount.minus(declared.getOrDefault(key, Money.ZERO));
                if (past.isPositive()) {
                    drawn.put(key, past);
                }
            });
            for (var key : union(drawn.keySet(), funding.keySet())) {
                Money moved = drawn.getOrDefault(key, Money.ZERO)
                        .minus(funding.getOrDefault(key, Money.ZERO))
                        .abs();
                if (!moved.isZero()) {
                    change = change.plus(RoundChange.of(Year.from(key.date()), moved));
                }
            }
            funding = drawn;
        }
        for (var entry : declared.entrySet()) {
            var key = entry.getKey();
            Money now = booked.getOrDefault(key, Money.ZERO).min(entry.getValue());
            Money before = paid.getOrDefault(key, entry.getValue());
            if (!now.equals(before)) {
                paid.put(key, now);
                change = change.plus(
                        RoundChange.of(Year.from(key.date()), before.minus(now).abs()));
            }
        }
        return change;
    }

    private static Set<TrustReceipt> union(Set<TrustReceipt> a, Set<TrustReceipt> b) {
        var all = new HashSet<>(a);
        all.addAll(b);
        return all;
    }

    /** Captures the declared trust dividends recorded so far in this run, for in-year replay restore. */
    public Snapshot snapshot() {
        return new Snapshot(new HashMap<>(declared));
    }

    /** Restores declared trust dividends in place to {@code snapshot}. */
    public void restore(Snapshot snapshot) {
        declared.clear();
        declared.putAll(snapshot.declared);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Snapshot {
        private final Map<TrustReceipt, Money> declared;
    }
}
