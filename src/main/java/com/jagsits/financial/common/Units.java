package com.jagsits.financial.common;

import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A number of shares or units (of a class, a security): held, issued, disposed of. Not an amount: a part of them over
 * a whole of them is an exact {@link Ratio}, never a quotient cut at some digits, so an amount shared by it is rounded
 * once, where its line writes it. Where the engine holds the whole as {@code Units}, the part is {@link #ratioTo} it;
 * where a count stays the request's {@code BigDecimal}, {@link Ratio#of(BigDecimal, BigDecimal)}. Unlike a
 * {@link UnitPrice}, the money one of them is worth; unlike a {@link Ratio}, a count, not a quotient. Not a record: its
 * builder would allocate on every sum of a holding's units, and its equals would be BigDecimal's, by scale.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Units implements Comparable<Units> {

    public static final Units ZERO = new Units(BigDecimal.ZERO);

    private final BigDecimal value;

    public static Units of(BigDecimal value) {
        return new Units(value);
    }

    /** The count as a request or another calculator takes it. */
    public BigDecimal value() {
        return value;
    }

    /** This part of {@code whole}, which is above nil, exact. */
    public Ratio ratioTo(Units whole) {
        return Ratio.of(value, whole.value);
    }

    public Units plus(Units other) {
        return new Units(value.add(other.value));
    }

    public Units minus(Units other) {
        return new Units(value.subtract(other.value));
    }

    public Units min(Units other) {
        return compareTo(other) <= 0 ? this : other;
    }

    public Units max(Units other) {
        return compareTo(other) >= 0 ? this : other;
    }

    public int signum() {
        return value.signum();
    }

    @Override
    public int compareTo(Units other) {
        return value.compareTo(other.value);
    }

    /** Equal counts are equal, whatever their decimals. */
    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof Units u && value.compareTo(u.value) == 0;
    }

    @Override
    public int hashCode() {
        return value.signum() == 0 ? 0 : value.stripTrailingZeros().hashCode();
    }

    @Override
    public String toString() {
        return value.toPlainString();
    }
}
