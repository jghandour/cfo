package com.jagsits.financial.common;

import static com.jagsits.financial.common.Money.MC;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Restates an amount (an inflation index, compounding, an index ratio, pro-rating, the CPP adjustment); amount ×
 * {@link Rate} is a piece of it instead.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Factor implements Comparable<Factor> {

    private static final long ONE_UNSCALED = LongMath.POW10[Rate.SCALE];

    public static final Factor ZERO = new Factor(0L, null);
    public static final Factor ONE = new Factor(ONE_UNSCALED, null);

    /** Unscaled value at {@link Rate#SCALE}, in {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}, when {@link #overflow} is null. */
    final long unscaled;

    /** Exact value at {@link Rate#SCALE} when outside {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}; disjoint from {@link #unscaled}. */
    final @Nullable BigDecimal overflow;

    static Factor ofUnscaled(long unscaled) {
        assert unscaled != Long.MIN_VALUE;
        if (unscaled == 0L) {
            return ZERO;
        }
        if (unscaled == ONE_UNSCALED) {
            return ONE;
        }
        return new Factor(unscaled, null);
    }

    private static Factor ofScaled(BigDecimal scaled) {
        assert scaled.scale() == Rate.SCALE : scaled;
        var u = scaled.unscaledValue();
        if (u.bitLength() < 64) {
            long l = u.longValue();
            if (l != Long.MIN_VALUE) {
                return ofUnscaled(l);
            }
        }
        return new Factor(0L, scaled);
    }

    @JsonCreator
    public static Factor of(BigDecimal value) {
        if (value.signum() == 0) {
            return ZERO;
        }
        if (BigDecimal.ONE.compareTo(value) == 0) {
            return ONE;
        }
        return ofScaled(value.setScale(Rate.SCALE, WorkingMoney.ROUNDING));
    }

    public static Factor of(long value) {
        if (value == 0L) {
            return ZERO;
        }
        if (value == 1L) {
            return ONE;
        }
        long limit = Long.MAX_VALUE / ONE_UNSCALED;
        if (value >= -limit && value <= limit) {
            return ofUnscaled(value * ONE_UNSCALED);
        }
        return of(BigDecimal.valueOf(value));
    }

    public BigDecimal value() {
        return overflow != null ? overflow : BigDecimal.valueOf(unscaled, Rate.SCALE);
    }

    public static final class DecimalMinValidator implements ConstraintValidator<DecimalMin, Factor> {
        private BigDecimal min = BigDecimal.ZERO;
        private boolean inclusive;

        @Override
        public void initialize(DecimalMin constraint) {
            min = new BigDecimal(constraint.value());
            inclusive = constraint.inclusive();
        }

        @Override
        public boolean isValid(@Nullable Factor value, ConstraintValidatorContext context) {
            return value == null
                    || (inclusive
                            ? value.value().compareTo(min) >= 0
                            : value.value().compareTo(min) > 0);
        }
    }

    public static final class DecimalMaxValidator implements ConstraintValidator<DecimalMax, Factor> {
        private BigDecimal max = BigDecimal.ZERO;
        private boolean inclusive;

        @Override
        public void initialize(DecimalMax constraint) {
            max = new BigDecimal(constraint.value());
            inclusive = constraint.inclusive();
        }

        @Override
        public boolean isValid(@Nullable Factor value, ConstraintValidatorContext context) {
            return value == null
                    || (inclusive
                            ? value.value().compareTo(max) <= 0
                            : value.value().compareTo(max) < 0);
        }
    }

    @JsonValue
    BigDecimal written() {
        return Rate.writtenAt6(value());
    }

    /** Writes every decimal (without trailing zeros), so a factor the engine computed survives JSON unchanged. */
    public static final class Exact extends StdSerializer<Factor> {
        public Exact() {
            super(Factor.class);
        }

        @Override
        public void serialize(Factor value, JsonGenerator generator, SerializationContext context) {
            generator.writeNumber(Rate.writtenExact(value.value()));
        }
    }

    public Factor plus(Factor other) {
        if (other.overflow == null && other.unscaled == 0L) {
            return this;
        }
        if (overflow == null && unscaled == 0L) {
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

    public Factor times(Factor other) {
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

    public Factor dividedBy(Factor other) {
        return of(value().divide(other.value(), MC));
    }

    public Factor pow(int n) {
        return n >= 0
                ? of(value().pow(n))
                : of(BigDecimal.ONE.divide(value().pow(-n), Rate.SCALE, WorkingMoney.ROUNDING));
    }

    /** A whole exponent exactly, any other as e^(y ln x), worked far past the scale ({@link Powers}). */
    public Factor pow(BigDecimal exponent) {
        if (exponent.signum() == 0) {
            return ONE;
        }
        if (exponent.stripTrailingZeros().scale() <= 0) {
            return pow(exponent.intValueExact());
        }
        return of(Powers.exp(Powers.ln(value()).multiply(exponent, Powers.PRECISION)));
    }

    public Factor root(int n) {
        return of(Powers.exp(Powers.ln(value()).divide(BigDecimal.valueOf(n), Powers.PRECISION)));
    }

    /** Half up (an index ratio as a statute rounds it). */
    public Factor roundedTo(int decimals) {
        return of(value().setScale(decimals, RoundingMode.HALF_UP));
    }

    /** This one when they're equal, as {@link BigDecimal#max} keeps. */
    public Factor max(Factor other) {
        return compareTo(other) >= 0 ? this : other;
    }

    @Override
    public int compareTo(Factor other) {
        if (overflow == null && other.overflow == null) {
            return Long.compare(unscaled, other.unscaled);
        }
        return value().compareTo(other.value());
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof Factor other)) {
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
}
