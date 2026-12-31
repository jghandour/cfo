package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * An exact quotient of two exact decimals, the model's own: a holder's shares of the issued shares (1 of 12 doesn't
 * terminate), and what it shares, compared and rounded exactly, so a part exactly half a cent from the cent is a tie
 * however many digits its decimal would take.
 *
 * @param numerator   an exact decimal
 * @param denominator an exact decimal, more than nil
 */
public record Quotient(BigDecimal numerator, BigDecimal denominator) implements Comparable<Quotient> {

    public static final Quotient ONE = of(BigDecimal.ONE);

    public Quotient {
        requireNonNull(numerator);
        requireNonNull(denominator);
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("a denominator is more than nil: " + denominator);
        }
    }

    /** An exact decimal as a quotient. */
    public static Quotient of(BigDecimal value) {
        return new Quotient(value, BigDecimal.ONE);
    }

    /** {@code part} of {@code whole}, exact. */
    public static Quotient of(BigDecimal part, BigDecimal whole) {
        return new Quotient(part, whole);
    }

    /** This times {@code amount}, exact. */
    public Quotient times(BigDecimal amount) {
        return new Quotient(numerator.multiply(amount), denominator);
    }

    /** One less this, exact: the rest of a share. */
    public Quotient rest() {
        return new Quotient(denominator.subtract(numerator), denominator);
    }

    public Quotient plus(Quotient other) {
        return new Quotient(
                numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    public Quotient minus(BigDecimal amount) {
        return new Quotient(numerator.subtract(amount.multiply(denominator)), denominator);
    }

    public Quotient abs() {
        return new Quotient(numerator.abs(), denominator);
    }

    public int signum() {
        return numerator.signum();
    }

    /** At the cent, half up, from the exact value. */
    public BigDecimal atTheCent() {
        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    /** As a decimal, to {@link Amounts#MC}'s digits: for a figure shown, not one worked further. */
    public BigDecimal decimal() {
        return numerator.divide(denominator, Amounts.MC);
    }

    /** Floored to the cent (toward minus infinity), from the exact value. */
    public BigDecimal floorToTheCent() {
        return numerator.divide(denominator, 2, RoundingMode.FLOOR);
    }

    /** {@code amount} over this, at the cent, half up, from the exact value. */
    public BigDecimal into(BigDecimal amount) {
        return amount.multiply(denominator).divide(numerator, 2, RoundingMode.HALF_UP);
    }

    /** Whether it's exactly one. */
    public boolean isOne() {
        return numerator.compareTo(denominator) == 0;
    }

    @Override
    public int compareTo(Quotient other) {
        return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
    }
}
