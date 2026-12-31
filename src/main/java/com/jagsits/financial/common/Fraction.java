package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * A fraction the Act gives (38 1/3% is 23/60), kept as its numerator and denominator: an amount times it is worked
 * exactly, the amount times the numerator and then divided by the denominator, never times a decimal cut at {@link
 * Rate#SCALE} digits.
 */
public final class Fraction {

    private final long numerator;
    private final long denominator;

    private Fraction(long numerator, long denominator) {
        if (denominator <= 0 || numerator < 0) {
            throw new IllegalArgumentException(
                    "a fraction of whole numbers, its denominator above nil: " + numerator + "/" + denominator);
        }
        this.numerator = numerator;
        this.denominator = denominator;
    }

    @JsonCreator
    public static Fraction of(
            @JsonProperty("numerator") long numerator, @JsonProperty("denominator") long denominator) {
        return new Fraction(numerator, denominator);
    }

    public long numerator() {
        return numerator;
    }

    public long denominator() {
        return denominator;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof Fraction other && numerator == other.numerator && denominator == other.denominator;
    }

    @Override
    public int hashCode() {
        return 31 * Long.hashCode(numerator) + Long.hashCode(denominator);
    }

    @Override
    public String toString() {
        return numerator + "/" + denominator;
    }
}
