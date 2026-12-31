package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * A rate or share as a decimal (0.025 for 2.5%). It multiplies {@link Money} and can't be added to it. Always at
 * {@link #SCALE} decimals: adding and comparing round nothing, multiplying rounds back to the scale.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Rate implements Comparable<Rate> {

    /** As fine as DECIMAL64 was on a rate or an inflation index. */
    public static final int SCALE = 16;

    private static final long ONE_UNSCALED = LongMath.POW10[SCALE];

    public static final Rate ZERO = new Rate(0L, null);
    public static final Rate ONE = new Rate(ONE_UNSCALED, null);

    /** Unscaled value at {@link #SCALE}, in {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}, when {@link #overflow} is null. */
    final long unscaled;

    /** Exact value at {@link #SCALE} when outside {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}; disjoint from {@link #unscaled}. */
    final @Nullable BigDecimal overflow;

    private static Rate ofUnscaled(long unscaled) {
        assert unscaled != Long.MIN_VALUE;
        if (unscaled == 0L) {
            return ZERO;
        }
        if (unscaled == ONE_UNSCALED) {
            return ONE;
        }
        return new Rate(unscaled, null);
    }

    private static Rate ofScaled(BigDecimal scaled) {
        assert scaled.scale() == SCALE : scaled;
        var u = scaled.unscaledValue();
        if (u.bitLength() < 64) {
            long l = u.longValue();
            if (l != Long.MIN_VALUE) {
                return ofUnscaled(l);
            }
        }
        return new Rate(0L, scaled);
    }

    @JsonCreator
    public static Rate of(BigDecimal value) {
        if (value.signum() == 0) {
            return ZERO;
        }
        if (BigDecimal.ONE.compareTo(value) == 0) {
            return ONE;
        }
        return ofScaled(value.setScale(SCALE, WorkingMoney.ROUNDING));
    }

    /** An exact share as a rate shows it, at a rate's places: what a response writes of a share held exactly. */
    public static Rate of(Ratio share) {
        return ofScaled(share.times(BigDecimal.ONE, SCALE, WorkingMoney.ROUNDING));
    }

    public static final class PositiveOrZeroValidator implements ConstraintValidator<PositiveOrZero, Rate> {
        @Override
        public boolean isValid(@Nullable Rate value, ConstraintValidatorContext context) {
            return value == null || !value.isNegative();
        }
    }

    public static final class DecimalMinValidator implements ConstraintValidator<DecimalMin, Rate> {
        private BigDecimal min = BigDecimal.ZERO;
        private boolean inclusive;

        @Override
        public void initialize(DecimalMin constraint) {
            min = new BigDecimal(constraint.value());
            inclusive = constraint.inclusive();
        }

        @Override
        public boolean isValid(@Nullable Rate value, ConstraintValidatorContext context) {
            return value == null
                    || (inclusive
                            ? value.value().compareTo(min) >= 0
                            : value.value().compareTo(min) > 0);
        }
    }

    public static final class DecimalMaxValidator implements ConstraintValidator<DecimalMax, Rate> {
        private BigDecimal max = BigDecimal.ZERO;
        private boolean inclusive;

        @Override
        public void initialize(DecimalMax constraint) {
            max = new BigDecimal(constraint.value());
            inclusive = constraint.inclusive();
        }

        @Override
        public boolean isValid(@Nullable Rate value, ConstraintValidatorContext context) {
            return value == null
                    || (inclusive
                            ? value.value().compareTo(max) <= 0
                            : value.value().compareTo(max) < 0);
        }
    }

    /** At most {@code fraction} decimals and {@code integer} digits before the point (a whole percent: 1 and 2). */
    public static final class DigitsValidator implements ConstraintValidator<Digits, Rate> {
        private int integer;
        private int fraction;

        @Override
        public void initialize(Digits constraint) {
            integer = constraint.integer();
            fraction = constraint.fraction();
        }

        @Override
        public boolean isValid(@Nullable Rate value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            BigDecimal stripped = value.value().stripTrailingZeros();
            return Math.max(stripped.scale(), 0) <= fraction && stripped.precision() - stripped.scale() <= integer;
        }
    }

    public static Rate of(String value) {
        return of(new BigDecimal(value));
    }

    public BigDecimal value() {
        return overflow != null ? overflow : BigDecimal.valueOf(unscaled, SCALE);
    }

    @JsonValue
    BigDecimal written() {
        return writtenAt6(value());
    }

    /** To 6 decimals, half up, without trailing zeros: how a rate or a factor is written. */
    static BigDecimal writtenAt6(BigDecimal value) {
        return value.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    /** All decimals kept by {@link Rate}, plain, without trailing zeros: for request fields holding a computed ratio. */
    static BigDecimal writtenExact(BigDecimal value) {
        if (value.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0, RoundingMode.UNNECESSARY) : stripped;
    }

    /** Writes all {@link #SCALE} decimals (without trailing zeros) so computed request ratios survive JSON unchanged. */
    public static final class Exact extends StdSerializer<Rate> {
        public Exact() {
            super(Rate.class);
        }

        @Override
        public void serialize(Rate value, JsonGenerator generator, SerializationContext context) {
            generator.writeNumber(writtenExact(value.value()));
        }
    }

    private static final int MAX_CACHED = 10_000;
    /**
     * Accounts grow between every pair of payment dates, so the same pairs repeat and a fractional power's series is
     * costly. Whole years are kept at scale 0.
     */
    private static final LoadingCache<Compounding, Factor> COMPOUNDED_CACHE = Caffeine.newBuilder()
            .maximumSize(MAX_CACHED)
            .build(key -> key.years.scale() == 0
                    ? Factor.of(BigDecimal.ONE.add(key.rate.value())).pow(key.years.intValueExact())
                    : Factor.of(BigDecimal.ONE.add(key.rate.value())).pow(key.years));

    public Factor compound(int years) {
        if (years == 0 || isZero()) {
            return Factor.ONE;
        }
        if (years == 1 && overflow == null) {
            long sum = ONE_UNSCALED + unscaled;
            if (((ONE_UNSCALED ^ sum) & (unscaled ^ sum)) >= 0 && sum != Long.MIN_VALUE) {
                return Factor.ofUnscaled(sum);
            }
        }
        return COMPOUNDED_CACHE.get(new Compounding(this, BigDecimal.valueOf(years)));
    }

    public Factor compound(BigDecimal years) {
        if (isZero() || years.signum() == 0) {
            return Factor.ONE;
        }
        int scale = years.scale();
        if (scale <= 0) {
            return compound(years.intValueExact());
        }
        if (years.precision() > scale && years.stripTrailingZeros().scale() <= 0) {
            return compound(years.intValueExact());
        }
        return COMPOUNDED_CACHE.get(new Compounding(this, years));
    }

    public Rate plus(Rate other) {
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
        return ofScaled(value().add(other.value()));
    }

    public Rate minus(Rate other) {
        if (other.isZero()) {
            return this;
        }
        if (overflow == null && other.overflow == null) {
            long diff = unscaled - other.unscaled;
            if (((unscaled ^ other.unscaled) & (unscaled ^ diff)) >= 0 && diff != Long.MIN_VALUE) {
                return ofUnscaled(diff);
            }
        }
        return ofScaled(value().subtract(other.value()));
    }

    public Rate times(Rate other) {
        if (overflow == null && other.overflow == null) {
            if (unscaled == 0L || other.unscaled == 0L) {
                return ZERO;
            }
            if (unscaled == ONE_UNSCALED) {
                return other;
            }
            if (other.unscaled == ONE_UNSCALED) {
                return this;
            }
            long product = LongMath.multiplyScale16HalfEven(unscaled, other.unscaled);
            if (product != LongMath.OVERFLOW) {
                return ofUnscaled(product);
            }
        }
        return of(value().multiply(other.value()));
    }

    public Rate times(Factor factor) {
        if (overflow == null && factor.overflow == null) {
            if (unscaled == 0L || factor.unscaled == 0L) {
                return ZERO;
            }
            if (factor.unscaled == ONE_UNSCALED) {
                return this;
            }
            long product = LongMath.multiplyScale16HalfEven(unscaled, factor.unscaled);
            if (product != LongMath.OVERFLOW) {
                return ofUnscaled(product);
            }
        }
        return of(value().multiply(factor.value()));
    }

    public Rate complement() {
        if (overflow == null) {
            long diff = ONE_UNSCALED - unscaled;
            if (((ONE_UNSCALED ^ unscaled) & (ONE_UNSCALED ^ diff)) >= 0 && diff != Long.MIN_VALUE) {
                return ofUnscaled(diff);
            }
        }
        return ofScaled(ONE.value().subtract(value()));
    }

    public boolean isZero() {
        return overflow == null ? unscaled == 0L : overflow.signum() == 0;
    }

    public boolean isPositive() {
        return overflow == null ? unscaled > 0L : overflow.signum() > 0;
    }

    public boolean isNegative() {
        return overflow == null ? unscaled < 0L : overflow.signum() < 0;
    }

    public Rate min(Rate other) {
        return compareTo(other) <= 0 ? this : other;
    }

    @Override
    public int compareTo(Rate other) {
        if (overflow == null && other.overflow == null) {
            return Long.compare(unscaled, other.unscaled);
        }
        return value().compareTo(other.value());
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof Rate other)) {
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
        return value().toPlainString();
    }

    /** BigDecimal's equals tells 0.5 from 0.50, so each scale is its own entry. */
    private static final class Compounding {
        private final Rate rate;
        private final BigDecimal years;
        private final int hash;

        private Compounding(Rate rate, BigDecimal years) {
            this.rate = requireNonNull(rate);
            this.years = requireNonNull(years);
            this.hash = 31 * rate.hashCode() + years.hashCode();
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o instanceof Compounding other && rate.equals(other.rate) && years.equals(other.years);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
