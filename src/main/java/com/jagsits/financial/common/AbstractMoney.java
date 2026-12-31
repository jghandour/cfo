package com.jagsits.financial.common;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What {@link Money} (whole cents, what a line writes and the books hold) and {@link WorkingMoney} (a formula's working
 * figure, unrounded) share: each is closed under its own arithmetic, never the other's, so which one a figure is shows
 * where it's declared.
 *
 * @param <T> the type itself
 */
public abstract class AbstractMoney<T extends AbstractMoney<T>> implements Comparable<T> {

    /** The amount, at Money's scale. */
    public abstract BigDecimal amount();

    /** One of this type at {@code amount}. */
    protected abstract T create(BigDecimal amount);

    public T plus(T other) {
        return create(amount().add(other.amount()));
    }

    public T minus(T other) {
        return create(amount().subtract(other.amount()));
    }

    public T negate() {
        return create(amount().negate());
    }

    @SuppressWarnings("unchecked") // T is this type (the class's bound)
    public T abs() {
        return signum() < 0 ? negate() : (T) this;
    }

    public int signum() {
        return amount().signum();
    }

    public boolean isPositive() {
        return signum() > 0;
    }

    public boolean isNegative() {
        return signum() < 0;
    }

    public boolean isGreaterThan(T other) {
        return compareTo(other) > 0;
    }

    public boolean isLessThan(T other) {
        return compareTo(other) < 0;
    }

    /** This one when they're equal. */
    @SuppressWarnings("unchecked") // T is this type (the class's bound)
    public T min(T other) {
        return compareTo(other) <= 0 ? (T) this : other;
    }

    /** This one when they're equal. */
    @SuppressWarnings("unchecked") // T is this type (the class's bound)
    public T max(T other) {
        return compareTo(other) >= 0 ? (T) this : other;
    }

    @SuppressWarnings("unchecked") // T is this type (the class's bound)
    public T atLeastZero() {
        return signum() < 0 ? create(BigDecimal.ZERO) : (T) this;
    }

    @SuppressWarnings("unchecked") // T is this type (the class's bound)
    public T atMostZero() {
        return signum() > 0 ? create(BigDecimal.ZERO) : (T) this;
    }

    @Override
    public int compareTo(T other) {
        return amount().compareTo(other.amount());
    }

    @Override
    public abstract boolean equals(@Nullable Object o);

    @Override
    public abstract int hashCode();
}
