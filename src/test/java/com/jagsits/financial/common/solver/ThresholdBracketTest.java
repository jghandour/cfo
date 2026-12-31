package com.jagsits.financial.common.solver;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.LongPredicate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A warm start finds what the search from nothing finds, whenever a test that fails never holds again further up (each
 * holding up to its threshold): for random thresholds and hints, the same answer, in fewer tests.
 */
class ThresholdBracketTest implements WithAssertions {

    private static final long FIRST = 16;
    private static final long MOST = 4_096;

    @Test
    void warmStartFindsWhatTheSearchFromNothingFinds() {
        var random = new Random(20261024);
        long coldRuns = 0;
        long warmRuns = 0;
        long nearRuns = 0;
        int nearCases = 0;
        int cases = 5_000;
        for (int i = 0; i < cases; i++) {
            // Thresholds from nothing holding past zero to beyond the most; hints near the threshold and anywhere.
            long threshold = random.nextInt(4_200);
            boolean near = random.nextBoolean();
            long hint = near ? Math.max(0, threshold + random.nextInt(21) - 10) : random.nextInt(4_200);
            LongPredicate holds = units -> units <= threshold;
            var cold = search(Threshold.Bracket.doubling(FIRST, MOST), holds);
            var warm = search(
                    hint == 0 ? Threshold.Bracket.doubling(FIRST, MOST) : Threshold.Bracket.galloping(hint, MOST),
                    holds);
            assertThat(warm.bracket().found())
                    .as("threshold %s, hint %s", threshold, hint)
                    .isEqualTo(cold.bracket().found());
            coldRuns += cold.probes().size();
            warmRuns += warm.probes().size();
            if (near) {
                nearRuns += warm.probes().size();
                nearCases++;
            }
        }
        assertThat(warmRuns).isLessThan(coldRuns);
        // A hint near the answer, as another plan's mostly is: under a third of the tests.
        assertThat(nearRuns * 3 * cases).isLessThan(coldRuns * nearCases);
    }

    @Test
    void aHintAtTheAnswerTakesTwoTests() {
        var warm = search(Threshold.Bracket.galloping(57, MOST), units -> units <= 57);
        assertThat(warm.bracket().found()).isEqualTo(57);
        assertThat(warm.probes()).containsExactly(57L, 58L);
    }

    /** From nothing: doubling until a test fails, then {@link Threshold#greatest}'s halving. */
    @Test
    void doublesThenHalvesAsGreatestDoes() {
        var cold = search(Threshold.Bracket.doubling(FIRST, MOST), units -> units <= 100);
        assertThat(cold.bracket().found()).isEqualTo(100);

        var halved = new ArrayList<Long>();
        Threshold.greatest(
                64,
                127,
                units -> {
                    halved.add(units);
                    return units <= 100;
                },
                Threshold.EVERY_HALVING);
        assertThat(cold.probes()).containsExactlyElementsOf(concat(List.of(16L, 32L, 64L, 128L), halved));
    }

    @Test
    void aheadListsTheGuessesTheNextStepsCouldTake() {
        assertThat(Threshold.Bracket.doubling(FIRST, MOST).ahead(2)).containsExactly(16L, 32L, 8L);
    }

    @Test
    void doublingReachesNonPowerOfTwoMost() {
        var atMost = search(Threshold.Bracket.doubling(16, 100), units -> units <= 100);
        assertThat(atMost.bracket().found()).isEqualTo(100);
        assertThat(atMost.probes()).containsExactly(16L, 32L, 64L, 100L);

        var belowMost = search(Threshold.Bracket.doubling(16, 100), units -> units <= 99);
        assertThat(belowMost.bracket().found()).isEqualTo(99);
        assertThat(belowMost.probes()).startsWith(16L, 32L, 64L, 100L);
    }

    @Test
    void doublingClampsFirstWhenFirstExceedsMost() {
        var atMost = search(Threshold.Bracket.doubling(50, 30), units -> units <= 30);
        assertThat(atMost.bracket().found()).isEqualTo(30);
        assertThat(atMost.probes()).containsExactly(30L);

        var belowMost = search(Threshold.Bracket.doubling(50, 30), units -> units <= 25);
        assertThat(belowMost.bracket().found()).isEqualTo(25);
        assertThat(belowMost.probes()).startsWith(30L);
    }

    @Test
    void doublingHandlesMostNearLongMaxValueWithoutOverflow() {
        var atMax = search(Threshold.Bracket.doubling(1, Long.MAX_VALUE), units -> true);
        assertThat(atMax.bracket().found()).isEqualTo(Long.MAX_VALUE);

        long target = Long.MAX_VALUE - 5;
        var nearMax = search(Threshold.Bracket.doubling(1, Long.MAX_VALUE), units -> units <= target);
        assertThat(nearMax.bracket().found()).isEqualTo(target);

        long cap = Long.MAX_VALUE - 10;
        var nearCap = search(Threshold.Bracket.doubling(16, cap), units -> units <= cap - 3);
        assertThat(nearCap.bracket().found()).isEqualTo(cap - 3);
    }

    private record Searched(Threshold.Bracket bracket, List<Long> probes) {}

    private static Searched search(Threshold.Bracket start, LongPredicate holds) {
        var bracket = start;
        var probes = new ArrayList<Long>();
        for (var guess = bracket.findNext(); guess.isPresent(); guess = bracket.findNext()) {
            probes.add(guess.getAsLong());
            bracket = bracket.after(guess.getAsLong(), holds.test(guess.getAsLong()));
        }
        return new Searched(bracket, probes);
    }

    private static List<Long> concat(List<Long> first, List<Long> then) {
        var all = new ArrayList<>(first);
        all.addAll(then);
        return all;
    }
}
