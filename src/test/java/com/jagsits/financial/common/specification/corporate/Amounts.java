package com.jagsits.financial.common.specification.corporate;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * The arithmetic every schedule shares. The Act rounds none of these amounts, so the model carries them exactly and
 * rounds a line to the cent only where the comparison writes it.
 */
public final class Amounts {

    public static final MathContext MC = MathContext.DECIMAL128;

    private Amounts() {}

    public static BigDecimal sum(BigDecimal... amounts) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal a : amounts) {
            total = total.add(a);
        }
        return total;
    }

    public static BigDecimal sum(Collection<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** "The amount, if any, by which", and ITA s. 257's nil for a formula that comes out negative. */
    public static BigDecimal nil(BigDecimal amount) {
        return amount.max(BigDecimal.ZERO);
    }

    public static BigDecimal excess(BigDecimal amount, BigDecimal over) {
        return nil(amount.subtract(over));
    }

    public static BigDecimal least(BigDecimal first, BigDecimal... others) {
        BigDecimal least = first;
        for (BigDecimal o : others) {
            least = least.min(o);
        }
        return least;
    }

    public static BigDecimal times(BigDecimal amount, BigDecimal rate) {
        return amount.multiply(rate, MC);
    }

    public static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        return numerator.divide(denominator, MC);
    }

    /**
     * A fraction the Act gives (38 1/3%, 30 2/3%, 100/28): an amount times it is the amount times the numerator over
     * the denominator, divided last, so a product the fraction makes whole or a half cent comes out exactly so.
     */
    public record Fraction(long numerator, long denominator) {
        public BigDecimal of(BigDecimal amount) {
            return ratio(amount.multiply(BigDecimal.valueOf(numerator)), BigDecimal.valueOf(denominator));
        }
    }

    /**
     * A figure the filer writes on a line of the T2, its schedules or T2054 (each filed in whole dollars: their
     * fillable copies' amount fields): to the nearest dollar, half up (the owner's convention, 2026-11-16), so the next
     * line reads the written figure. From the figure first taken to 20 places, as {@link #cents}.
     */
    public static BigDecimal line(BigDecimal amount) {
        return toTwentyPlaces(amount).setScale(0, RoundingMode.HALF_UP);
    }

    /**
     * The amount to 20 places, half up; one of 20 places or fewer as it stands (the same figure, without its digits
     * written out to 20).
     */
    private static BigDecimal toTwentyPlaces(BigDecimal amount) {
        return amount.scale() <= 20 ? amount : amount.setScale(20, RoundingMode.HALF_UP);
    }

    /** {@link #line} on each figure, as a schedule's column of them is written. */
    public static java.util.List<BigDecimal> lines(java.util.List<BigDecimal> amounts) {
        return amounts.stream().map(Amounts::line).toList();
    }

    /** A part of an amount as a line in dollars can have it within the amount: the dollars in it. */
    public static BigDecimal dollarsWithin(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.DOWN);
    }

    /** An amount as a line in dollars has it written: to the nearest dollar, half up. */
    public static BigDecimal dollarsOf(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP);
    }

    /** A figure written at the cent, half up, from the amount to 20 decimals first ({@link #cents}). */
    public static BigDecimal atTheCent(BigDecimal amount) {
        return toTwentyPlaces(amount).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * To the cent, half up, from the amount to 20 decimals first: a rate the law gives as a fraction (38 1/3%) is held
     * to 34 digits, so an exact half cent (38 1/3% of $92,762.10 is $35,558.805) comes out a hair under it.
     */
    public static String cents(BigDecimal amount) {
        return atTheCent(amount).toPlainString();
    }
}
