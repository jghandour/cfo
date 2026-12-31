package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The money one unit is worth (a share's fair market value): finer than a cent, so not {@link Money}. A number of units
 * times it ({@link #valueOf}) is the only way back to money.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class UnitPrice implements Comparable<UnitPrice> {

    public static final UnitPrice ZERO = of(BigDecimal.ZERO);

    private final BigDecimal value;

    @JsonCreator
    public static UnitPrice of(BigDecimal value) {
        return new UnitPrice(value);
    }

    public static UnitPrice of(long value) {
        return of(BigDecimal.valueOf(value));
    }

    /** Each of {@code units}' part of {@code worth}. */
    public static UnitPrice per(Money worth, BigDecimal units) {
        return of(worth.dividedBy(units).amount());
    }

    public BigDecimal value() {
        return value;
    }

    /** What {@code units} of it are worth, unrounded: made money where a line writes it. */
    public WorkingMoney valueOf(BigDecimal units) {
        return WorkingMoney.of(value.multiply(units));
    }

    /** A null passes, for @NotNull to report. */
    public static final class PositiveOrZeroValidator implements ConstraintValidator<PositiveOrZero, UnitPrice> {
        @Override
        public boolean isValid(@Nullable UnitPrice value, ConstraintValidatorContext context) {
            return value == null || value.value.signum() >= 0;
        }
    }

    @JsonValue
    BigDecimal written() {
        return value.stripTrailingZeros();
    }

    @Override
    public int compareTo(UnitPrice other) {
        return value.compareTo(other.value);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof UnitPrice other && value.compareTo(other.value) == 0;
    }

    @Override
    public int hashCode() {
        return value.stripTrailingZeros().hashCode();
    }

    @Override
    public String toString() {
        return value.toPlainString();
    }
}
