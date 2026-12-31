package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A stress case's changes to the law, each from its year; none: the law as the reference data has it.
 *
 * @param capitalGainsInclusion a capital gains inclusion rate in place of the law's; none: the law's
 */
@Builder(toBuilder = true)
public record LawChanges(@Nullable CapitalGainsInclusion capitalGainsInclusion) {

    public static final LawChanges NONE = LawChanges.builder().build();

    /** These, each rule {@code later} changes changed as it has it (a stress case's change laid over a sweep's). */
    public LawChanges then(LawChanges later) {
        return toBuilder()
                .capitalGainsInclusion(
                        later.capitalGainsInclusion == null ? capitalGainsInclusion : later.capitalGainsInclusion)
                .build();
    }

    public Rate capitalGainsInclusionRate(Year year, Rate law) {
        return capitalGainsInclusion == null || year.isBefore(capitalGainsInclusion.from())
                ? law
                : capitalGainsInclusion.rate();
    }

    /** Inclusion rate in force on {@code date}: the change takes effect on January 1 of its year. */
    public Rate capitalGainsInclusionRate(LocalDate date, Rate law) {
        return capitalGainsInclusion == null
                        || date.isBefore(capitalGainsInclusion.from().atDay(1))
                ? law
                : capitalGainsInclusion.rate();
    }

    /**
     * What comes off an individual's or a graduated rate estate's taxable capital gains for the year (the 2024
     * proposal's s. 38.01): the change's rate less its lower rate on {@code netGains} up to its threshold, so those are
     * included at the lower rate; nothing without a change in force or a threshold.
     */
    public WorkingMoney capitalGainsReduction(Year year, Money netGains) {
        if (capitalGainsInclusion == null || year.isBefore(capitalGainsInclusion.from())) {
            return WorkingMoney.ZERO;
        }
        return capitalGainsInclusion
                .findLowerRate()
                .map(lower -> netGains.atLeastZero()
                        .min(capitalGainsInclusion.lowerRateUpTo())
                        .toWorking()
                        .times(capitalGainsInclusion.rate().minus(lower)))
                .orElse(WorkingMoney.ZERO);
    }

    /**
     * A capital gains inclusion rate from a year: on all of a corporation's or a trust's gains, and on an individual's
     * or a graduated rate estate's above lowerRateUpTo of a year's net gains, the first at lowerRate.
     *
     * @param lowerRateUpTo the year's net gains included at lowerRate; zero without one
     * @param lowerRate     the rate on the first lowerRateUpTo; none: no lower tier
     */
    @Builder(toBuilder = true)
    public record CapitalGainsInclusion(
            Year from,
            Rate rate,
            Money lowerRateUpTo,
            @Nullable Rate lowerRate) {

        public CapitalGainsInclusion {
            requireNonNull(from);
            requireNonNull(rate);
            requireNonNull(lowerRateUpTo);
        }

        public Optional<Rate> findLowerRate() {
            return Optional.ofNullable(lowerRate);
        }
    }
}
