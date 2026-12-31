package com.jagsits.financial.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import org.jspecify.annotations.Nullable;

public final class Years {

    /**
     * days ÷ 365 and days ÷ 366, by days up to a year, worked out once: accounts grow between every pair of flow dates.
     */
    private static final BigDecimal[][] FRACTIONS = fractions();

    private Years() {}

    public static int between(Year from, Year to) {
        return to.getValue() - from.getValue();
    }

    public static LocalDate lastDay(Year year) {
        return year.atMonth(12).atEndOfMonth();
    }

    /** The part of a year from one date to another: the days between ÷ the days in the first date's year. */
    public static BigDecimal fractionBetween(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        int length = from.lengthOfYear();
        if (days < 0 || days >= FRACTIONS[0].length) {
            return fraction(days, length);
        }
        return FRACTIONS[length - 365][(int) days];
    }

    private static BigDecimal[][] fractions() {
        var fractions = new BigDecimal[2][367];
        for (int length = 365; length <= 366; length++) {
            for (int days = 0; days < fractions[0].length; days++) {
                fractions[length - 365][days] = fraction(days, length);
            }
        }
        return fractions;
    }

    private static BigDecimal fraction(long days, int yearLength) {
        return BigDecimal.valueOf(days).divide(BigDecimal.valueOf(yearLength), Money.MC);
    }

    public static final class MinValidator implements ConstraintValidator<Min, Year> {
        private long min;

        @Override
        public void initialize(Min constraint) {
            min = constraint.value();
        }

        @Override
        public boolean isValid(@Nullable Year value, ConstraintValidatorContext context) {
            return value == null || value.getValue() >= min;
        }
    }

    public static final class MaxValidator implements ConstraintValidator<Max, Year> {
        private long max;

        @Override
        public void initialize(Max constraint) {
            max = constraint.value();
        }

        @Override
        public boolean isValid(@Nullable Year value, ConstraintValidatorContext context) {
            return value == null || value.getValue() <= max;
        }
    }
}
