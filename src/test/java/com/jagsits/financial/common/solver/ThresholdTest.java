package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ThresholdTest implements WithAssertions {

    @Property(tries = Tries.NORMAL)
    void matchesBruteForceWithoutHint(
            @ForAll("lows") long low, @ForAll("widths") long width, @ForAll("offsets") long thresholdOffset) {
        long high = low + width;
        long threshold = low + thresholdOffset;
        Set<Long> seen = new HashSet<>();
        var calls = new AtomicInteger();

        var solved = Threshold.least(
                low,
                high,
                x -> {
                    assertThat(seen.add(x)).as("cached %s", x).isTrue();
                    calls.incrementAndGet();
                    return x >= threshold;
                },
                64);

        if (threshold <= high) {
            long expected = Math.max(low, threshold);
            assertThat(solved.value()).isEqualTo(expected);
            assertThat(solved.convergence().settled()).isTrue();
            assertThat(solved.convergence().steps()).isEqualTo(calls.get());
        } else {
            assertThat(solved.value()).isEqualTo(high);
            assertThat(solved.convergence().settled()).isFalse();
        }
    }

    @Property(tries = Tries.NORMAL)
    void matchesBruteForceWithHint(
            @ForAll("lows") long low,
            @ForAll("widths") long width,
            @ForAll("offsets") long thresholdOffset,
            @ForAll("offsets") long hintOffset) {
        long high = low + width;
        long threshold = low + thresholdOffset;
        long hint = low + hintOffset;
        Set<Long> seen = new HashSet<>();
        var calls = new AtomicInteger();

        var solved = Threshold.least(
                low,
                high,
                x -> {
                    assertThat(seen.add(x)).as("cached %s", x).isTrue();
                    calls.incrementAndGet();
                    return x >= threshold;
                },
                hint,
                64);

        if (threshold <= high) {
            long expected = Math.max(low, threshold);
            assertThat(solved.value()).isEqualTo(expected);
            assertThat(solved.convergence().settled()).isTrue();
            assertThat(solved.convergence().steps()).isEqualTo(calls.get());
        } else {
            assertThat(solved.value()).isEqualTo(high);
            assertThat(solved.convergence().settled()).isFalse();
        }
    }

    @Test
    void gallopIsCheapNearHintAndLogarithmicFarAway() {
        long answer = 50_000;

        var exact = Threshold.least(0, 100_000, x -> x >= answer, answer, 100);
        assertThat(exact.value()).isEqualTo(answer);
        assertThat(exact.convergence().settled()).isTrue();
        assertThat(exact.convergence().steps()).isEqualTo(2);

        var oneBelow = Threshold.least(0, 100_000, x -> x >= answer, answer - 1, 100);
        assertThat(oneBelow.value()).isEqualTo(answer);
        assertThat(oneBelow.convergence().steps()).isEqualTo(2);

        var oneAbove = Threshold.least(0, 100_000, x -> x >= answer, answer + 1, 100);
        assertThat(oneAbove.value()).isEqualTo(answer);
        assertThat(oneAbove.convergence().steps()).isLessThanOrEqualTo(4);

        var far = Threshold.least(0, 1_000_000, x -> x >= 900_000, 10, 100);
        assertThat(far.value()).isEqualTo(900_000);
        assertThat(far.convergence().settled()).isTrue();
        assertThat(far.convergence().steps()).isLessThanOrEqualTo(42);
    }

    @Test
    void edgeRangesAndFalseAtHigh() {
        var singleTrue = Threshold.least(7, 7, x -> true, 10);
        assertThat(singleTrue.value()).isEqualTo(7);
        assertThat(singleTrue.convergence().settled()).isTrue();
        assertThat(singleTrue.convergence().steps()).isEqualTo(1);

        var singleFalse = Threshold.least(7, 7, x -> false, 10);
        assertThat(singleFalse.value()).isEqualTo(7);
        assertThat(singleFalse.convergence().settled()).isFalse();

        var adjacent = Threshold.least(7, 8, x -> x >= 8, 7, 10);
        assertThat(adjacent.value()).isEqualTo(8);
        assertThat(adjacent.convergence().settled()).isTrue();
        assertThat(adjacent.convergence().steps()).isEqualTo(2);

        var holdsAtLow = Threshold.least(10, 100, x -> true, 10, 10);
        assertThat(holdsAtLow.value()).isEqualTo(10);
        assertThat(holdsAtLow.convergence().settled()).isTrue();
        assertThat(holdsAtLow.convergence().steps()).isEqualTo(1);

        var neverHolds = Threshold.least(10, 100, x -> false, 50, 30);
        assertThat(neverHolds.value()).isEqualTo(100);
        assertThat(neverHolds.convergence().settled()).isFalse();
    }

    @Test
    void stopsShortAtLimitReturningTightestUpperBound() {
        var calls = new AtomicInteger();
        var solved = Threshold.least(
                0,
                100_000,
                x -> {
                    calls.incrementAndGet();
                    return x >= 12_345;
                },
                3);

        assertThat(calls).hasValue(3);
        assertThat(solved.convergence().settled()).isFalse();
        assertThat(solved.convergence().steps()).isEqualTo(3);
        assertThat(solved.value()).isGreaterThanOrEqualTo(12_345);
    }

    @Test
    void neverThrowsOnNonMonotonicPredicate() {
        var calls = new AtomicInteger();
        var solved = Threshold.least(
                0,
                1_000,
                x -> {
                    calls.incrementAndGet();
                    return (x % 7) == 0;
                },
                500,
                25);

        assertThat(calls.get()).isLessThanOrEqualTo(25);
        assertThat(solved.value()).isBetween(0L, 1_000L);
    }

    @Test
    void moneyConvenienceOverloadsSearchWholeCents() {
        var noHint = Threshold.least(Money.ZERO, Money.of(100), m -> !m.isLessThan(Money.of("37.01")), 30);
        assertThat(noHint.value()).isEqualTo(Money.of("37.01"));
        assertThat(noHint.convergence().settled()).isTrue();

        var hinted = Threshold.least(
                Money.ZERO, Money.of(100), m -> !m.isLessThan(Money.of("37.01")), Money.of("37.00"), 30);
        assertThat(hinted.value()).isEqualTo(Money.of("37.01"));
        assertThat(hinted.convergence().settled()).isTrue();
        assertThat(hinted.convergence().steps()).isEqualTo(2);
    }

    @Property(tries = Tries.NORMAL)
    void greatestMatchesBruteForceNeverTestingLow(
            @ForAll("lows") long low, @ForAll("widths") long width, @ForAll("offsets") long lastOffset) {
        long high = low + width;
        long last = low + lastOffset;
        Set<Long> seen = new HashSet<>();

        var solved = Threshold.greatest(
                low,
                high,
                x -> {
                    assertThat(x).as("low tested").isNotEqualTo(low);
                    assertThat(seen.add(x)).as("probed again %s", x).isTrue();
                    return x <= last;
                },
                Threshold.EVERY_HALVING);

        assertThat(solved.value()).isEqualTo(Math.clamp(last, low, high));
        assertThat(solved.convergence().settled()).isTrue();
        assertThat(solved.convergence().steps()).isEqualTo(seen.size());
    }

    @Property(tries = Tries.NORMAL)
    void leastGivenHighMatchesBruteForceNeverTestingHigh(
            @ForAll("lows") long low, @ForAll("widths") long width, @ForAll("offsets") long thresholdOffset) {
        long high = low + width;
        long threshold = low + thresholdOffset;
        Set<Long> seen = new HashSet<>();

        var solved = Threshold.leastGivenHigh(
                low,
                high,
                x -> {
                    assertThat(x).as("high tested").isNotEqualTo(high);
                    assertThat(seen.add(x)).as("probed again %s", x).isTrue();
                    return x >= threshold;
                },
                Threshold.EVERY_HALVING);

        assertThat(solved.value()).isEqualTo(Math.clamp(threshold, low, high));
        assertThat(solved.convergence().settled()).isTrue();
    }

    /** A predicate that isn't one-way answers by the points probed: the middle of what's open, rounded up. */
    @Test
    void greatestProbesTheMiddleRoundedUp() {
        var probes = new ArrayList<Long>();

        var solved = Threshold.greatest(
                0,
                10,
                x -> {
                    probes.add(x);
                    return x <= 3;
                },
                Threshold.EVERY_HALVING);

        assertThat(probes).containsExactly(5L, 2L, 3L, 4L);
        assertThat(solved.value()).isEqualTo(3);
    }

    /** The middle of what's open, rounded down: {@link Threshold#least}'s, its high never tested. */
    @Test
    void leastGivenHighProbesTheMiddleRoundedDown() {
        var probes = new ArrayList<Long>();

        var solved = Threshold.leastGivenHigh(
                0,
                10,
                x -> {
                    probes.add(x);
                    return x >= 7;
                },
                Threshold.EVERY_HALVING);

        assertThat(probes).containsExactly(5L, 8L, 7L, 6L);
        assertThat(solved.value()).isEqualTo(7);
    }

    @Test
    void greatestStopsShortAtTheGreatestKnownToHold() {
        var solved = Threshold.greatest(0, 100_000, x -> x <= 60_000, 3);

        assertThat(solved.convergence().settled()).isFalse();
        assertThat(solved.convergence().steps()).isEqualTo(3);
        assertThat(solved.value()).isEqualTo(50_000);
    }

    @Test
    void greatestAndLeastGivenHighOverWholeCents() {
        var greatest = Threshold.greatest(
                Money.ZERO, Money.of(100), m -> !m.isGreaterThan(Money.of("37.01")), Threshold.EVERY_HALVING);
        assertThat(greatest.value()).isEqualTo(Money.of("37.01"));

        var least = Threshold.leastGivenHigh(
                Money.ZERO, Money.of(100), m -> !m.isLessThan(Money.of("37.01")), Threshold.EVERY_HALVING);
        assertThat(least.value()).isEqualTo(Money.of("37.01"));
    }

    @Test
    void bracketGallopingWithNonPositiveHintTerminatesAndFindsAnswer() {
        for (long hint : new long[] {0, -1, -100}) {
            var bracket = Threshold.Bracket.galloping(hint, 100);
            int steps = 0;
            while (bracket.findNext().isPresent()) {
                long guess = bracket.findNext().orElseThrow();
                assertThat(guess).isPositive();
                bracket = bracket.after(guess, guess <= 37);
                assertThat(++steps).as("hint=%s must terminate", hint).isLessThan(64);
            }
            assertThat(bracket.found()).isEqualTo(37);
        }
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> lows() {
        return Arbitraries.longs().between(-500, 500);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> widths() {
        return Arbitraries.longs().between(0, 500);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> offsets() {
        return Arbitraries.longs().between(-50, 550);
    }
}
