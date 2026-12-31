package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collector;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * A formula's working figure: money unrounded, as the governments' formulas carry their intermediates (T4127 chapter
 * 1), made {@link Money} only where a line is written ({@link #toMoney}). Never written or read: a response that shows
 * one shows its Money at the line's precision.
 */
@JsonSerialize(using = WorkingMoney.Refused.class)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class WorkingMoney extends AbstractMoney<WorkingMoney> {

    /** As fine as DECIMAL64's 16 significant digits were on a household's amounts; coarser moves results. */
    public static final int SCALE = 10;

    static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;

    private static final long CENTS_TO_WORKING = 100_000_000L;
    private static final long MAX_CENTS_LONG = Long.MAX_VALUE / CENTS_TO_WORKING;

    public static final WorkingMoney ZERO = new WorkingMoney(0L, null);

    /** Unscaled value at {@link #SCALE}, in {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}, when {@link #overflow} is null. */
    final long unscaled;

    /** Exact value at {@link #SCALE} when outside {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}; disjoint from {@link #unscaled}. */
    final @Nullable BigDecimal overflow;

    static WorkingMoney ofUnscaled(long unscaled) {
        assert unscaled != Long.MIN_VALUE;
        return unscaled == 0 ? ZERO : new WorkingMoney(unscaled, null);
    }

    static WorkingMoney ofCents(long cents) {
        if (cents == 0) {
            return ZERO;
        }
        if (cents >= -MAX_CENTS_LONG && cents <= MAX_CENTS_LONG) {
            return new WorkingMoney(cents * CENTS_TO_WORKING, null);
        }
        return ofScaled(BigDecimal.valueOf(cents, 2).setScale(SCALE, ROUNDING));
    }

    private static WorkingMoney ofScaled(BigDecimal scaled) {
        assert scaled.scale() == SCALE : scaled;
        var u = scaled.unscaledValue();
        if (u.bitLength() < 64) {
            long l = u.longValue();
            if (l != Long.MIN_VALUE) {
                return ofUnscaled(l);
            }
        }
        return new WorkingMoney(0L, scaled);
    }

    public static WorkingMoney of(BigDecimal amount) {
        int scale = amount.scale();
        if (scale >= 0 && scale <= SCALE && amount.precision() <= 18) {
            var u = amount.unscaledValue();
            if (u.bitLength() < 64) {
                long raw = u.longValue();
                if (scale == SCALE) {
                    if (raw != Long.MIN_VALUE) {
                        return ofUnscaled(raw);
                    }
                } else {
                    long factor = LongMath.POW10[SCALE - scale];
                    long limit = Long.MAX_VALUE / factor;
                    if (raw >= -limit && raw <= limit) {
                        return ofUnscaled(raw * factor);
                    }
                }
            }
        }
        return ofScaled(amount.setScale(SCALE, ROUNDING));
    }

    /** {@code dollars}, exact, as a working figure: rounded once, to its places ({@link Money#ofDollars}). */
    public static WorkingMoney ofDollars(Ratio dollars) {
        return ofScaled(dollars.times(BigDecimal.ONE, SCALE, ROUNDING));
    }

    @Override
    public BigDecimal amount() {
        return overflow != null ? overflow : BigDecimal.valueOf(unscaled, SCALE);
    }

    @Override
    protected WorkingMoney create(BigDecimal amount) {
        return of(amount);
    }

    private boolean isZero() {
        return overflow == null && unscaled == 0;
    }

    @Override
    public int signum() {
        return overflow != null ? overflow.signum() : Long.signum(unscaled);
    }

    @Override
    public WorkingMoney plus(WorkingMoney other) {
        if (other.isZero()) {
            return this;
        }
        if (isZero()) {
            return other;
        }
        if (overflow == null && other.overflow == null) {
            long sum = unscaled + other.unscaled;
            if (((unscaled ^ sum) & (other.unscaled ^ sum)) >= 0 && sum != Long.MIN_VALUE) {
                return ofUnscaled(sum);
            }
        }
        return ofScaled(amount().add(other.amount()));
    }

    @Override
    public WorkingMoney minus(WorkingMoney other) {
        if (other.isZero()) {
            return this;
        }
        if (overflow == null && other.overflow == null) {
            long diff = unscaled - other.unscaled;
            if (((unscaled ^ other.unscaled) & (unscaled ^ diff)) >= 0 && diff != Long.MIN_VALUE) {
                return ofUnscaled(diff);
            }
        }
        return ofScaled(amount().subtract(other.amount()));
    }

    @Override
    public WorkingMoney negate() {
        if (isZero()) {
            return ZERO;
        }
        return overflow == null ? new WorkingMoney(-unscaled, null) : ofScaled(overflow.negate());
    }

    @Override
    public WorkingMoney abs() {
        if (overflow == null) {
            return unscaled < 0 ? new WorkingMoney(-unscaled, null) : this;
        }
        return overflow.signum() < 0 ? ofScaled(overflow.negate()) : this;
    }

    @Override
    public WorkingMoney atLeastZero() {
        return signum() < 0 ? ZERO : this;
    }

    @Override
    public WorkingMoney atMostZero() {
        return signum() > 0 ? ZERO : this;
    }

    @Override
    public int compareTo(WorkingMoney other) {
        if (overflow == null && other.overflow == null) {
            return Long.compare(unscaled, other.unscaled);
        }
        return amount().compareTo(other.amount());
    }

    public WorkingMoney times(Rate rate) {
        if (overflow == null && rate.overflow == null) {
            long product = LongMath.multiplyScale16HalfEven(unscaled, rate.unscaled);
            if (product != LongMath.OVERFLOW) {
                return ofUnscaled(product);
            }
        }
        return of(amount().multiply(rate.value()));
    }

    public WorkingMoney times(Factor factor) {
        if (overflow == null && factor.overflow == null) {
            long product = LongMath.multiplyScale16HalfEven(unscaled, factor.unscaled);
            if (product != LongMath.OVERFLOW) {
                return ofUnscaled(product);
            }
        }
        return of(amount().multiply(factor.value()));
    }

    /** The amount times the numerator, divided by the denominator once. */
    public WorkingMoney times(Fraction fraction) {
        return times(fraction.numerator()).dividedBy(fraction.denominator());
    }

    /** The amount times an exact share, rounded once. */
    public WorkingMoney times(Ratio ratio) {
        if (overflow == null && ratio.fitsLong()) {
            long result = LongMath.multiplyDivideHalfEven(unscaled, ratio.num(), ratio.den());
            if (result != LongMath.OVERFLOW) {
                return ofUnscaled(result);
            }
        }
        return ofScaled(ratio.times(amount(), SCALE, ROUNDING));
    }

    public WorkingMoney times(BigDecimal factor) {
        if (isZero() || factor.signum() == 0) {
            return ZERO;
        }
        if (overflow == null && factor.precision() <= 18) {
            int scale = factor.scale();
            if (scale >= 0 && scale <= 16) {
                long raw = factor.unscaledValue().longValue();
                long mul = LongMath.POW10[16 - scale];
                long limit = Long.MAX_VALUE / mul;
                if (raw >= -limit && raw <= limit) {
                    long product = LongMath.multiplyScale16HalfEven(unscaled, raw * mul);
                    if (product != LongMath.OVERFLOW) {
                        return ofUnscaled(product);
                    }
                }
            } else if (scale > 16 && scale <= 24 && unscaled % CENTS_TO_WORKING == 0) {
                long cents = unscaled / CENTS_TO_WORKING;
                long raw = factor.unscaledValue().longValue();
                long mul = LongMath.POW10[24 - scale];
                long limit = Long.MAX_VALUE / mul;
                if (cents >= -limit && cents <= limit) {
                    long product = LongMath.multiplyScale16HalfEven(cents * mul, raw);
                    if (product != LongMath.OVERFLOW) {
                        return ofUnscaled(product);
                    }
                }
            }
        }
        return of(amount().multiply(factor));
    }

    public WorkingMoney times(long factor) {
        if (factor == 0 || isZero()) {
            return ZERO;
        }
        if (factor == 1) {
            return this;
        }
        if (overflow == null && factor != Long.MIN_VALUE) {
            long absFactor = factor < 0 ? -factor : factor;
            long limit = Long.MAX_VALUE / absFactor;
            if (unscaled >= -limit && unscaled <= limit) {
                return ofUnscaled(unscaled * factor);
            }
        }
        return ofScaled(amount().multiply(BigDecimal.valueOf(factor)));
    }

    public WorkingMoney dividedBy(BigDecimal divisor) {
        return ofScaled(amount().divide(divisor, SCALE, ROUNDING));
    }

    public WorkingMoney dividedBy(long divisor) {
        if (overflow == null) {
            if (divisor > 0) {
                return ofUnscaled(LongMath.dividePositive(unscaled, divisor, ROUNDING));
            }
            if (divisor < 0 && divisor != Long.MIN_VALUE) {
                return ofUnscaled(LongMath.dividePositive(-unscaled, -divisor, ROUNDING));
            }
        }
        return dividedBy(BigDecimal.valueOf(divisor));
    }

    public WorkingMoney dividedBy(Factor divisor) {
        if (overflow == null && divisor.overflow == null && divisor.unscaled > 0) {
            long result = LongMath.multiplyDivideHalfEven(unscaled, LongMath.POW10[Rate.SCALE], divisor.unscaled);
            if (result != LongMath.OVERFLOW) {
                return ofUnscaled(result);
            }
        }
        return dividedBy(divisor.value());
    }

    /** The amount times the denominator, divided by the numerator once. */
    public WorkingMoney dividedBy(Fraction fraction) {
        return times(fraction.denominator()).dividedBy(fraction.numerator());
    }

    public WorkingMoney dividedBy(Rate rate) {
        if (overflow == null && rate.overflow == null && rate.unscaled > 0) {
            long result = LongMath.multiplyDivideHalfEven(unscaled, LongMath.POW10[Rate.SCALE], rate.unscaled);
            if (result != LongMath.OVERFLOW) {
                return ofUnscaled(result);
            }
        }
        return dividedBy(rate.value());
    }

    /** Rounded once: the product is exact. */
    public WorkingMoney proRata(BigDecimal part, BigDecimal whole) {
        return ofScaled(amount().multiply(part).divide(whole, SCALE, ROUNDING));
    }

    public WorkingMoney proRata(long part, long whole) {
        if (overflow == null && whole > 0 && part != Long.MIN_VALUE) {
            if (part == 0 || unscaled == 0) {
                return ZERO;
            }
            long result = LongMath.multiplyDivideHalfEven(unscaled, part, whole);
            if (result != LongMath.OVERFLOW) {
                return ofUnscaled(result);
            }
        }
        return proRata(BigDecimal.valueOf(part), BigDecimal.valueOf(whole));
    }

    public WorkingMoney proRata(AbstractMoney<?> part, AbstractMoney<?> whole) {
        if (part instanceof Money p && whole instanceof Money w) {
            return proRata(p.cents(), w.cents());
        }
        if (part instanceof WorkingMoney p
                && whole instanceof WorkingMoney w
                && p.overflow == null
                && w.overflow == null) {
            if (w.unscaled > 0) {
                return proRata(p.unscaled, w.unscaled);
            }
        }
        return proRata(part.amount(), whole.amount());
    }

    /** Its ratio to {@code other}, as {@link Money#ratioTo}. */
    public BigDecimal ratioTo(AbstractMoney<?> other) {
        return amount().divide(other.amount(), Money.MC);
    }

    /** Its share of {@code whole}, at a rate's scale. */
    public Rate shareOf(AbstractMoney<?> whole) {
        return Rate.of(amount().divide(whole.amount(), Rate.SCALE, ROUNDING));
    }

    /** Its share of {@code whole} as a form writes a percentage: to {@code scale} decimals, the way {@code mode} rounds. */
    public Rate shareOf(AbstractMoney<?> whole, int scale, RoundingMode mode) {
        return Rate.of(amount().divide(whole.amount(), scale, mode));
    }

    /** The money a line writes of it: to the precision's least amount, the way {@code mode} rounds. */
    public Money toMoney(Precision precision, RoundingMode mode) {
        return toMoney(precision.getIncrement(), mode);
    }

    /** The money a line writes of it in multiples of {@code increment} (five cents, say), the way {@code mode} rounds. */
    public Money toMoney(Money increment, RoundingMode mode) {
        long stepCents = increment.cents();
        if (overflow == null && stepCents > 0 && stepCents <= MAX_CENTS_LONG) {
            long stepUnits = stepCents * CENTS_TO_WORKING;
            long steps = LongMath.dividePositive(unscaled, stepUnits, mode);
            if (stepCents == 1) {
                return Money.ofCents(steps);
            }
            long limit = Long.MAX_VALUE / stepCents;
            if (steps >= -limit && steps <= limit) {
                return Money.ofCents(steps * stepCents);
            }
        }
        var step = increment.amount();
        return Money.of(amount().divide(step, 0, mode).multiply(step));
    }

    /**
     * Progressive tax over ordered (possibly overlapping after indexing) brackets, matching
     * {@code sum_i max(0, min(nextFrom_i, income) - from_i) * rate_i} in {@link WorkingMoney} precision without
     * per-bracket allocations.
     */
    public static <B> WorkingMoney bracketTax(
            WorkingMoney income, List<B> brackets, Function<B, Money> fromFn, Function<B, Rate> rateFn) {
        int n = brackets.size();
        if (n == 0 || income.signum() <= 0) {
            return ZERO;
        }
        if (income.overflow == null) {
            long unscaledTax = bracketTaxUnscaled(income.unscaled, brackets, fromFn, rateFn);
            if (unscaledTax != LongMath.OVERFLOW) {
                return ofUnscaled(unscaledTax);
            }
        }
        return bracketTaxFallback(income, brackets, fromFn, rateFn);
    }

    /**
     * Chart tax (Schedule 1 / Form 428 Part A): tax up to the highest bracket start strictly below {@code income}
     * rounded to cents HALF_UP, plus the tax above that start rounded to cents HALF_UP, without intermediate
     * {@link WorkingMoney} allocations.
     */
    public static <B> Money chartTax(
            Money income, List<B> brackets, Function<B, Money> fromFn, Function<B, Rate> rateFn) {
        int n = brackets.size();
        if (n == 0 || income.signum() <= 0) {
            return Money.ZERO;
        }
        long incomeCents = income.cents();
        long belowCents = 0L;
        for (int i = 0; i < n; i++) {
            long fc = fromFn.apply(brackets.get(i)).cents();
            if (incomeCents > fc && fc > belowCents) {
                belowCents = fc;
            }
        }
        if (incomeCents <= MAX_CENTS_LONG && belowCents <= MAX_CENTS_LONG) {
            long toBelow =
                    belowCents == 0L ? 0L : bracketTaxUnscaled(belowCents * CENTS_TO_WORKING, brackets, fromFn, rateFn);
            long toIncome = bracketTaxUnscaled(incomeCents * CENTS_TO_WORKING, brackets, fromFn, rateFn);
            if (toBelow != LongMath.OVERFLOW && toIncome != LongMath.OVERFLOW) {
                long diff = toIncome - toBelow;
                if (((toIncome ^ toBelow) & (toIncome ^ diff)) >= 0 && diff != Long.MIN_VALUE) {
                    long belowRounded = LongMath.dividePositive(toBelow, CENTS_TO_WORKING, RoundingMode.HALF_UP);
                    long aboveRounded = LongMath.dividePositive(diff, CENTS_TO_WORKING, RoundingMode.HALF_UP);
                    long total = belowRounded + aboveRounded;
                    if (((belowRounded ^ total) & (aboveRounded ^ total)) >= 0) {
                        return Money.ofCents(total);
                    }
                }
            }
        }
        WorkingMoney toBelow = bracketTax(Money.ofCents(belowCents).toWorking(), brackets, fromFn, rateFn);
        return toBelow.toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .plus(bracketTax(income.toWorking(), brackets, fromFn, rateFn)
                        .minus(toBelow)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    private static <B> long bracketTaxUnscaled(
            long inc, List<B> brackets, Function<B, Money> fromFn, Function<B, Rate> rateFn) {
        int n = brackets.size();
        long tax = 0L;
        for (int i = 0; i < n; i++) {
            B b = brackets.get(i);
            long fromCents = fromFn.apply(b).cents();
            Rate r = rateFn.apply(b);
            if (r.overflow != null || fromCents < -MAX_CENTS_LONG || fromCents > MAX_CENTS_LONG) {
                return LongMath.OVERFLOW;
            }
            long from = fromCents * CENTS_TO_WORKING;
            long to;
            if (i + 1 < n) {
                long nextCents = fromFn.apply(brackets.get(i + 1)).cents();
                if (nextCents < -MAX_CENTS_LONG || nextCents > MAX_CENTS_LONG) {
                    return LongMath.OVERFLOW;
                }
                to = Math.min(nextCents * CENTS_TO_WORKING, inc);
            } else {
                to = inc;
            }
            if (to > from) {
                long band = to - from;
                if (((to ^ from) & (to ^ band)) < 0 || band == Long.MIN_VALUE) {
                    return LongMath.OVERFLOW;
                }
                long part = LongMath.multiplyScale16HalfEven(band, r.unscaled);
                if (part == LongMath.OVERFLOW) {
                    return LongMath.OVERFLOW;
                }
                long sum = tax + part;
                if (((tax ^ sum) & (part ^ sum)) < 0 || sum == Long.MIN_VALUE) {
                    return LongMath.OVERFLOW;
                }
                tax = sum;
            }
        }
        return tax;
    }

    private static <B> WorkingMoney bracketTaxFallback(
            WorkingMoney income, List<B> brackets, Function<B, Money> fromFn, Function<B, Rate> rateFn) {
        WorkingMoney tax = ZERO;
        int n = brackets.size();
        for (int i = 0; i < n; i++) {
            WorkingMoney from = fromFn.apply(brackets.get(i)).toWorking();
            WorkingMoney to =
                    i + 1 < n ? fromFn.apply(brackets.get(i + 1)).toWorking().min(income) : income;
            if (to.isGreaterThan(from)) {
                tax = tax.plus(to.minus(from).times(rateFn.apply(brackets.get(i))));
            }
        }
        return tax;
    }

    public static WorkingMoney sum(Collection<WorkingMoney> amounts) {
        var total = ZERO;
        for (var amount : amounts) {
            total = total.plus(amount);
        }
        return total;
    }

    public static Collector<WorkingMoney, ?, WorkingMoney> summing() {
        return Collector.of(
                () -> new WorkingMoney[] {ZERO},
                (total, m) -> total[0] = total[0].plus(m),
                (a, b) -> new WorkingMoney[] {a[0].plus(b[0])},
                total -> total[0]);
    }

    /** Never written: a working figure is made money at its line first. */
    static final class Refused extends StdSerializer<WorkingMoney> {
        Refused() {
            super(WorkingMoney.class);
        }

        @Override
        public void serialize(WorkingMoney value, JsonGenerator generator, SerializationContext context) {
            throw new IllegalStateException(
                    "a working figure (" + value + ") is never written: make it Money at its line's precision");
        }
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof WorkingMoney other)) {
            return false;
        }
        if (overflow == null) {
            return other.overflow == null && unscaled == other.unscaled;
        }
        return other.overflow != null && overflow.equals(other.overflow);
    }

    @Override
    public int hashCode() {
        return overflow == null ? Long.hashCode(unscaled) : overflow.hashCode();
    }

    @Override
    public String toString() {
        return amount().toPlainString();
    }
}
