package com.jagsits.financial.common;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import java.math.RoundingMode;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A taxpayer's net capital losses of other years, one balance a loss year, each at its loss year's inclusion rate, and
 * what a year's claim takes of them (s. 111(1.1)(a), (3)(b)(ii)), the loss years keyed by {@code K}: a corporation's by
 * its taxation year's last day (T2 Schedule 4, Part 6, "Year of origin"), as two of its taxation years may end in one
 * calendar year. Individuals and trusts wrap this type via {@link NetCapitalLosses} for their s. 111(1.1)(b) and (2)(b)
 * claims.
 *
 * @param balances by loss year, oldest first; none at nil
 */
@Builder(toBuilder = true)
public record NetCapitalLossBalances<K extends Comparable<? super K>>(Map<K, Money> balances) {

    public NetCapitalLossBalances {
        if (balances.isEmpty()) {
            balances = Map.of();
        } else {
            var sorted = new TreeMap<K, Money>();
            balances.forEach((lossYear, balance) -> {
                if (!balance.isZero()) {
                    sorted.put(lossYear, balance);
                }
            });
            balances = sorted.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(sorted));
        }
    }

    public static <K extends Comparable<? super K>> NetCapitalLossBalances<K> of(Map<K, Money> balances) {
        return NetCapitalLossBalances.<K>builder().balances(balances).build();
    }

    public static <K extends Comparable<? super K>> NetCapitalLossBalances<K> none() {
        return NetCapitalLossBalances.<K>builder().balances(Map.of()).build();
    }

    public boolean isNone() {
        return balances.isEmpty();
    }

    public Money of(K lossYear) {
        return balances.getOrDefault(lossYear, Money.ZERO);
    }

    /**
     * The balances of the loss years before {@code year}: those s. 111(3)(b)(ii) has deducted before any of its own
     * loss, a later year's (carried back to it) coming after.
     */
    public NetCapitalLossBalances<K> before(K year) {
        if (balances.isEmpty()) {
            return this;
        }
        var earlier = new LinkedHashMap<K, Money>();
        for (var entry : balances.entrySet()) {
            if (entry.getKey().compareTo(year) < 0) {
                earlier.put(entry.getKey(), entry.getValue());
            }
        }
        return earlier.size() == balances.size() ? this : of(earlier);
    }

    Ratio atTheYearsRateExact(InclusionRates<K> rates) {
        Ratio total = Ratio.ZERO;
        for (var entry : balances.entrySet()) {
            total = total.plus(rates.atTheYearsRate(entry.getKey(), entry.getValue()));
        }
        return total;
    }

    /**
     * The balances at {@code rates}' year's rate, unrounded: the most a year's claim may take (s. 111(1.1)(a), the total
     * of A × B/C, which no provision rounds).
     */
    public WorkingMoney atTheYearsRate(InclusionRates<K> rates) {
        return balances.isEmpty() ? WorkingMoney.ZERO : WorkingMoney.ofDollars(atTheYearsRateExact(rates));
    }

    /** The balances in full (at 100%, T2 Schedule 4 line 200), each divided by its own loss year's inclusion rate. */
    public Money inFull(InclusionRates<K> rates) {
        if (balances.isEmpty()) {
            return Money.ZERO;
        }
        Ratio total = Ratio.ZERO;
        for (var entry : balances.entrySet()) {
            total = total.plus(Ratio.inDollars(entry.getValue()).dividedBy(Ratio.of(rates.rateOf(entry.getKey()))));
        }
        return Money.of(total.rounded(RoundingMode.HALF_UP));
    }

    /**
     * What a claim at the year's rate takes of the balances, the oldest first (s. 111(3)(b)(ii)): each balance whole
     * while the claim covers it at the year's rate, then of the next the part the rest of the claim is (s. 111(3)(a)
     * (i.1)). A claim past the balances takes them all. Each balance's part at the year's rate is exact (s. 111(1.1)(a)
     * sums A × B/C without intermediate rounding); only the A taken of the last balance reached is written at the cent.
     */
    public Applied<K> apply(Money claim, InclusionRates<K> rates) {
        return apply(claim, rates, false);
    }

    Applied<K> apply(Money claim, InclusionRates<K> rates, boolean exhaustAtRoundedTotal) {
        if (balances.isEmpty() || !claim.isPositive()) {
            return Applied.<K>builder().taken(Map.of()).left(this).build();
        }
        var taken = new LinkedHashMap<K, Money>();
        Ratio left = Ratio.inDollars(claim);
        Ratio totalAtYearsRate = Ratio.ZERO;
        for (var entry : balances.entrySet()) {
            if (!left.isPositive() && !exhaustAtRoundedTotal) {
                break;
            }
            K lossYear = entry.getKey();
            Money balance = entry.getValue();
            Ratio atTheYearsRate = rates.atTheYearsRate(lossYear, balance);
            if (exhaustAtRoundedTotal) {
                totalAtYearsRate = totalAtYearsRate.plus(atTheYearsRate);
            }
            if (left.isPositive()) {
                if (left.compareTo(atTheYearsRate) >= 0) {
                    taken.put(lossYear, balance);
                    left = left.minus(atTheYearsRate);
                } else {
                    Money part = rates.atTheLossYearsRate(lossYear, left).min(balance);
                    if (part.isPositive()) {
                        taken.put(lossYear, part);
                    }
                    left = Ratio.ZERO;
                }
            }
        }
        if (exhaustAtRoundedTotal && !claim.isLessThan(Money.ofDollars(totalAtYearsRate))) {
            return Applied.<K>builder().taken(balances).left(none()).build();
        }
        return Applied.<K>builder().taken(taken).left(minus(taken)).build();
    }

    public NetCapitalLossBalances<K> plus(K lossYear, Money loss) {
        if (loss.isZero()) {
            return this;
        }
        var more = new LinkedHashMap<>(balances);
        more.merge(lossYear, loss, Money::plus);
        return of(more);
    }

    public NetCapitalLossBalances<K> plus(Map<K, Money> losses) {
        if (losses.isEmpty()) {
            return this;
        }
        var more = new LinkedHashMap<>(balances);
        losses.forEach((lossYear, loss) -> more.merge(lossYear, loss, Money::plus));
        return of(more);
    }

    public NetCapitalLossBalances<K> minus(Map<K, Money> taken) {
        if (taken.isEmpty() || balances.isEmpty()) {
            return this;
        }
        var less = new LinkedHashMap<>(balances);
        taken.forEach((lossYear, amount) -> less.merge(lossYear, amount.negate(), Money::plus));
        return of(less);
    }

    /**
     * What a claim took from each loss year's balance and the balances remaining after it.
     *
     * @param taken by loss year, what the claim took of each balance, at its rate
     * @param left  the balances after it
     */
    @Builder(toBuilder = true)
    public record Applied<K extends Comparable<? super K>>(Map<K, Money> taken, NetCapitalLossBalances<K> left) {

        public Applied {
            taken = taken.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(taken));
            requireNonNull(left);
        }
    }

    /**
     * The capital gains inclusion rates a year's return converts net capital losses at (s. 111(1.1)(a)): B, the year's,
     * and C, each loss year's, the one in force for the calendar year it ends in ({@code yearOf}) or a stress case's
     * from its year; a person's and a trust's too ({@link NetCapitalLosses}).
     *
     * @param yearsOwn  B where it isn't the rate in force for {@code year}: a taxation year a stress case's change falls
     *                  inside, at its blended rate; none: by its year
     * @param lossYears C for each loss year whose rate isn't the one in force for it (such a year's, as filed); left
     *                  out: by the calendar year it ends in
     * @param yearOf    the calendar year a loss year ends in, whose rate in force is its C where none is named
     */
    @Builder(toBuilder = true)
    public record InclusionRates<K>(
            Year year,
            Rate law,
            LawChanges changes,
            @Nullable Rate yearsOwn,
            Map<K, Rate> lossYears,
            Function<? super K, Year> yearOf) {

        public InclusionRates {
            requireNonNull(year);
            requireNonNull(law);
            requireNonNull(changes);
            lossYears = lossYears.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(lossYears));
            requireNonNull(yearOf);
        }

        /** A person's, whose loss years are calendar years: each at the rate in force for it. */
        public static InclusionRates<Year> ofCalendarYears(Year year, Rate law, LawChanges changes) {
            return InclusionRates.<Year>builder()
                    .year(year)
                    .law(law)
                    .changes(changes)
                    .lossYears(Map.of())
                    .yearOf(Function.identity())
                    .build();
        }

        /** A × B/C: a loss of {@code lossYear}, at its rate, as the year deducts it, exact. */
        public Ratio atTheYearsRate(K lossYear, Money loss) {
            Rate b = yearsRate();
            Rate c = rateOf(lossYear);
            Ratio amount = Ratio.inDollars(loss);
            return b.equals(c) ? amount : amount.times(Ratio.of(b)).dividedBy(Ratio.of(c));
        }

        /** The A that gives {@code deducted} at the year's rate: × C/B, to the cent. */
        public Money atTheLossYearsRate(K lossYear, Ratio deducted) {
            Rate b = yearsRate();
            Rate c = rateOf(lossYear);
            return Money.ofDollars(
                    b.equals(c) ? deducted : deducted.times(Ratio.of(c)).dividedBy(Ratio.of(b)));
        }

        /** The inclusion rate of the year claiming the deduction (B). */
        public Rate yearsRate() {
            return yearsOwn != null ? yearsOwn : changes.capitalGainsInclusionRate(year, law);
        }

        /** The inclusion rate of a loss year {@code of} (C): from {@code lossYears} when named, else in force for it. */
        public Rate rateOf(K of) {
            var named = lossYears.get(of);
            return named != null ? named : changes.capitalGainsInclusionRate(yearOf.apply(of), law);
        }
    }
}
