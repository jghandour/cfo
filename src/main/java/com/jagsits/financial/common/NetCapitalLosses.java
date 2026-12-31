package com.jagsits.financial.common;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.NetCapitalLossBalances.InclusionRates;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * An individual's or a trust's net capital losses of other years over {@link NetCapitalLossBalances}, one balance a loss
 * year, each at its loss year's inclusion rate as CRA keeps them (T4037 ch. 5), and what a year's claim takes of them
 * (s. 111(1.1), (2), (3)). Each balance's part at the year's rate is summed unrounded via {@link NetCapitalLossBalances}
 * and rounded once at the cent, with their s. 111(1.1)(b) and (2)(b) claims beside it. The loss years are keyed by
 * {@code K}: a person's by calendar year, an estate's or a trust's by its taxation year's last day, as two of its
 * taxation years may end in one calendar year (s. 249(4.1), s. 104(13.4)(a)).
 *
 * @param pool balances by loss year, oldest first; none at nil
 */
@Builder(toBuilder = true)
public record NetCapitalLosses<K extends Comparable<? super K>>(NetCapitalLossBalances<K> pool) {

    public NetCapitalLosses {
        requireNonNull(pool);
    }

    public Map<K, Money> balances() {
        return pool.balances();
    }

    public static <K extends Comparable<? super K>> NetCapitalLosses<K> of(NetCapitalLossBalances<K> pool) {
        return NetCapitalLosses.<K>builder().pool(pool).build();
    }

    public static <K extends Comparable<? super K>> NetCapitalLosses<K> of(Map<K, Money> balances) {
        return NetCapitalLosses.<K>builder()
                .pool(NetCapitalLossBalances.of(balances))
                .build();
    }

    public static <K extends Comparable<? super K>> NetCapitalLosses<K> none() {
        return NetCapitalLosses.<K>builder().pool(NetCapitalLossBalances.none()).build();
    }

    /**
     * Whether a loss year's inclusion rate was one-half, as the engine takes every balance's: 1988 to 2000's weren't
     * (docs/model/README.md, Scope).
     */
    public static boolean atOneHalf(Year lossYear) {
        var rules = LossRules.current();
        return lossYear.isBefore(rules.getNetCapitalLossNotOneHalfFrom())
                || lossYear.isAfter(rules.getNetCapitalLossNotOneHalfTo());
    }

    /**
     * Whether {@code lossYear} is a loss year a net capital loss balance may be applied from in {@code year}: not the
     * year itself, at most three years after it (s. 111(1)(b)), and at one-half ({@link #atOneHalf}).
     */
    public static boolean applicable(Year year, Year lossYear) {
        return !lossYear.equals(year)
                && !lossYear.isAfter(year.plusYears(CarryBackWindow.YEARS))
                && atOneHalf(lossYear);
    }

    /**
     * The balances at {@code rates}' year's rate, summed unrounded across balances and rounded once to the cent: the
     * most a year's claim may take (s. 111(1.1)(a)).
     */
    public Money atTheYearsRate(InclusionRates<K> rates) {
        return pool.isNone() ? Money.ZERO : Money.ofDollars(pool.atTheYearsRateExact(rates));
    }

    /**
     * What a claim at the year's rate takes of the balances, the oldest first (s. 111(3)(b)(ii)): each balance whole
     * while the claim covers it at the year's rate, then of the next the part the rest of the claim is (s. 111(3)(a)
     * (i.1)). A claim at or past the pool's {@link #atTheYearsRate} exhausts every balance without leaving a
     * rounding-stranded cent.
     */
    public Applied<K> apply(Money claim, InclusionRates<K> rates) {
        if (pool.isNone() || !claim.isPositive()) {
            return Applied.<K>builder().taken(Map.of()).left(this).build();
        }
        var applied = pool.apply(claim, rates, true);
        return Applied.<K>builder()
                .taken(applied.taken())
                .left(applied.taken().isEmpty() ? this : NetCapitalLosses.of(applied.left()))
                .build();
    }

    /**
     * In the year of death and the year before, the most line 25300 may claim (s. 111(2)(b)'s (1.1)): (a), what {@code
     * gains} (the s. 3(b) amount) take of the balances at the year's rate, and (b), the rest of them claimed, at their
     * loss years' own rates (T4011 ch. 5: "readjust the loss that remains").
     */
    public Money mostAgainstAnyIncome(Money gains, InclusionRates<K> rates) {
        if (pool.isNone()) {
            return Money.ZERO;
        }
        if (!gains.isPositive()) {
            return Money.sum(pool.balances().values());
        }
        Money againstGains = gains.min(atTheYearsRate(rates));
        return againstGains.plus(
                Money.sum(apply(againstGains, rates).left().balances().values()));
    }

    /**
     * With a pre-1986 capital loss balance, the most line 25300 may deduct of the balances (s. 111(1.1)): (a), what
     * {@code gains} take of them at the year's rate, and (b), of the rest at their loss years' own rates, at most
     * {@code otherIncome} (the least of $2,000 and the balance).
     */
    public Money mostAgainstOtherIncome(Money gains, Money otherIncome, InclusionRates<K> rates) {
        if (pool.isNone()) {
            return Money.ZERO;
        }
        if (!gains.isPositive()) {
            return otherIncome.min(Money.sum(pool.balances().values()));
        }
        Money againstGains = gains.min(atTheYearsRate(rates));
        return againstGains.plus(otherIncome.min(
                Money.sum(apply(againstGains, rates).left().balances().values())));
    }

    /**
     * With a pre-1986 capital loss balance, what a claim takes of the balances, the oldest first: as far as {@code
     * gains} go at the year's rate ((a)), then up to {@code otherIncome} at the loss years' own ((b), s. 111(1.1)(b):
     * what the claim leaves past (a)), and the rest of the claim, which deducts nothing, at the year's rate (s.
     * 111(3)(a)(i.1)).
     *
     * @return what it takes, and of the claim what (b) deducts
     */
    public AppliedAgainstOtherIncome<K> applyAgainstOtherIncome(
            Money claim, Money gains, Money otherIncome, InclusionRates<K> rates) {
        if (pool.isNone() || !claim.isPositive()) {
            return AppliedAgainstOtherIncome.<K>builder()
                    .applied(Applied.<K>builder().taken(Map.of()).left(this).build())
                    .againstGains(Money.ZERO)
                    .againstOtherIncome(Money.ZERO)
                    .build();
        }
        Money againstGains = gains.isPositive() ? claim.min(gains).min(atTheYearsRate(rates)) : Money.ZERO;
        var first = apply(againstGains, rates);
        Money deducted = claim.minus(againstGains)
                .min(otherIncome)
                .min(Money.sum(first.left().balances().values()));
        var second = first.left().applyAtFace(deducted);
        var rest = second.left().apply(claim.minus(againstGains).minus(deducted), rates);
        var taken = new LinkedHashMap<>(first.taken());
        second.taken().forEach((lossYear, amount) -> taken.merge(lossYear, amount, Money::plus));
        rest.taken().forEach((lossYear, amount) -> taken.merge(lossYear, amount, Money::plus));
        return AppliedAgainstOtherIncome.<K>builder()
                .applied(Applied.<K>builder().taken(taken).left(rest.left()).build())
                .againstGains(againstGains)
                .againstOtherIncome(deducted)
                .build();
    }

    /**
     * In the year of death and the year before, what a claim takes of the balances, the oldest first: as far as {@code
     * gains} go at the year's rate ((a)), the rest at the loss years' own ((b), s. 111(2)(b)).
     */
    public Applied<K> applyAgainstAnyIncome(Money claim, Money gains, InclusionRates<K> rates) {
        if (pool.isNone() || !claim.isPositive()) {
            return Applied.<K>builder().taken(Map.of()).left(this).build();
        }
        Money againstGains = gains.isPositive() ? claim.min(gains).min(atTheYearsRate(rates)) : Money.ZERO;
        var first = apply(againstGains, rates);
        var rest = first.left().applyAtFace(claim.minus(againstGains));
        var taken = new LinkedHashMap<>(first.taken());
        rest.taken().forEach((lossYear, amount) -> taken.merge(lossYear, amount, Money::plus));
        return Applied.<K>builder().taken(taken).left(rest.left()).build();
    }

    /** What a claim at the loss years' own rates takes of the balances, the oldest first: each at its own amount. */
    private Applied<K> applyAtFace(Money claim) {
        if (pool.isNone() || !claim.isPositive()) {
            return Applied.<K>builder().taken(Map.of()).left(this).build();
        }
        var taken = new LinkedHashMap<K, Money>();
        Money left = claim;
        for (var entry : pool.balances().entrySet()) {
            if (!left.isPositive()) {
                break;
            }
            Money part = left.min(entry.getValue());
            taken.put(entry.getKey(), part);
            left = left.minus(part);
        }
        return Applied.<K>builder().taken(taken).left(minus(taken)).build();
    }

    public NetCapitalLosses<K> plus(K lossYear, Money loss) {
        if (loss.isZero()) {
            return this;
        }
        return NetCapitalLosses.of(pool.plus(lossYear, loss));
    }

    public NetCapitalLosses<K> plus(Map<K, Money> losses) {
        if (losses.isEmpty()) {
            return this;
        }
        return NetCapitalLosses.of(pool.plus(losses));
    }

    public NetCapitalLosses<K> minus(Map<K, Money> taken) {
        if (taken.isEmpty() || pool.isNone()) {
            return this;
        }
        return NetCapitalLosses.of(pool.minus(taken));
    }

    /**
     * The balances of the loss years before {@code year}: those s. 111(3)(b)(ii) has deducted before any of its own
     * loss, a later year's (carried back to it) coming after.
     */
    public NetCapitalLosses<K> before(K year) {
        var earlier = pool.before(year);
        return earlier.equals(pool) ? this : NetCapitalLosses.of(earlier);
    }

    public Money of(K lossYear) {
        return pool.of(lossYear);
    }

    public boolean isNone() {
        return pool.isNone();
    }

    /**
     * A claim applied with a pre-1986 capital loss balance: what it took, and what it deducts under s. 111(1.1)'s (a),
     * against the gains, and (b), against other income.
     */
    @Builder(toBuilder = true)
    public record AppliedAgainstOtherIncome<K extends Comparable<? super K>>(
            Applied<K> applied, Money againstGains, Money againstOtherIncome) {

        public AppliedAgainstOtherIncome {
            requireNonNull(applied);
            requireNonNull(againstGains);
            requireNonNull(againstOtherIncome);
        }
    }

    /**
     * What a claim took from each loss year's balance and the balances remaining after it.
     *
     * @param taken by loss year, what the claim took of each balance, at its rate
     * @param left  the balances after it
     */
    @Builder(toBuilder = true)
    public record Applied<K extends Comparable<? super K>>(Map<K, Money> taken, NetCapitalLosses<K> left) {

        public Applied {
            taken = taken.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(taken));
            requireNonNull(left);
        }
    }
}
