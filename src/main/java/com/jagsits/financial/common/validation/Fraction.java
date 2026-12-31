package com.jagsits.financial.common.validation;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/** Exact rational fraction used to validate shareholdings and fixed-claim shares without rounding drift. */
@Builder(toBuilder = true)
public record Fraction(BigDecimal numerator, BigDecimal denominator) {

    public Fraction {
        requireNonNull(numerator);
        requireNonNull(denominator);
    }

    public static Fraction of(BigDecimal numerator, BigDecimal denominator) {
        return Fraction.builder().numerator(numerator).denominator(denominator).build();
    }

    public Fraction plus(Fraction other) {
        if (denominator.compareTo(other.denominator) == 0) {
            return of(numerator.add(other.numerator), denominator);
        }
        return of(
                numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    public boolean exceedsOne() {
        return numerator.compareTo(denominator) > 0;
    }
}
