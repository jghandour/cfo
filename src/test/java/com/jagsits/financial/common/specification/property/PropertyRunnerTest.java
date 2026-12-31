package com.jagsits.financial.common.specification.property;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** The properties' runner on properties of its own: what a run draws, when it fails and what it reports. */
class PropertyRunnerTest implements WithAssertions {

    @Test
    void aFailingCaseIsShrunkToTheSmallestThatFails() {
        assertThatThrownBy(() -> run("failsFromAThousand"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("failsFromAThousand failed at try")
                .hasMessageContaining("shrunk to: [1000]")
                .hasMessageContaining("-Dspecification.seed=");
    }

    @Test
    void edgeCaseDrawsShrinkToTheSmallestThatFailsAndReplayIdentically() {
        // Seed 4173273444317369213 previously drew max (100_000_000) via the edge-case branch and failed to shrink.
        assertThatThrownBy(() -> run("failsFromAThousandSeeded"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("shrunk to: [1000]");
        assertThatThrownBy(() -> run("failsNearMax"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("shrunk to: [99999990]");

        long[][] ranges = {
            {0, 100_000_000}, {-100_000_000, 0}, {-50_000, 100_000_000}, {-100_000_000, 50_000}, {-10, 20}, {5, 100}
        };
        var random = new java.util.SplittableRandom(1);
        for (long[] range : ranges) {
            for (boolean uniform : new boolean[] {false, true}) {
                for (int i = 0; i < 200; i++) {
                    var src = Source.random(random.split(), true);
                    long drawn = Whole.draw(src, range[0], range[1], uniform);
                    long replayed = Whole.draw(Source.replaying(src.choices(), true), range[0], range[1], uniform);
                    assertThat(replayed)
                            .as("range=[%d,%d] uniform=%s", range[0], range[1], uniform)
                            .isEqualTo(drawn);
                }
            }
        }
    }

    @Test
    void aFailingListIsShrunkToItsFewestAndSmallestElements() {
        assertThatThrownBy(() -> run("failsWithThreeElements")).hasMessageContaining("shrunk to: [[0, 0, 0]]");
    }

    @Test
    void aShrunkCaseStaysWithinWhatItsArbitraryDraws() {
        assertThatThrownBy(() -> run("alwaysFails")).hasMessageContaining("shrunk to: [5, [7, 7]]");
    }

    @Test
    void aSeedDrawsTheSameTriesHoweverManyAreAsked() throws Throwable {
        var fixtures = new Fixtures();
        run(fixtures, "recordsTenTries");
        run(fixtures, "recordsTwentyTries");
        assertThat(fixtures.twenty).hasSize(20);
        assertThat(fixtures.twenty.stream().distinct().count()).isGreaterThan(10);
        assertThat(fixtures.twenty.subList(0, 10)).isEqualTo(fixtures.ten);
    }

    @Test
    void aRunDiscardingTooManyTriesFails() {
        assertThatThrownBy(() -> run("assumesTooMuch"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("checked only 0 of 100 tries");
    }

    @Test
    void aBooleanAndAnEnumAreDrawnWithoutAProvider() throws Throwable {
        var fixtures = new Fixtures();
        run(fixtures, "drawsABooleanAndAnEnum");
        assertThat(fixtures.flags).containsOnly(true, false);
        assertThat(fixtures.sides).containsOnly(Side.values());
    }

    @Test
    void aSmallRangeIsDrawnEvenlyAndAWideOneBySize() {
        var small = Arbitraries.integers().between(-3, 6).withoutEdgeCases();
        var counts = new Integer[10];
        java.util.Arrays.fill(counts, 0);
        small.sampleStream(1).limit(10_000).forEach(n -> counts[n + 3]++);
        assertThat(counts).allSatisfy(count -> assertThat(count).isBetween(800, 1_200));

        var wide = Arbitraries.longs().between(0, 100_000_000).withoutEdgeCases();
        long belowAThousand =
                wide.sampleStream(1).limit(10_000).filter(n -> n < 1_000).count();
        assertThat(belowAThousand).isBetween(3_000L, 5_000L);
        assertThat(Arbitraries.longs()
                        .between(0, 100_000_000)
                        .uniform()
                        .withoutEdgeCases()
                        .sampleStream(1)
                        .limit(10_000))
                .filteredOn(n -> n < 1_000)
                .isEmpty();
    }

    @Test
    void edgeCasesAreDrawnUnlessLeftOut() {
        var range = Arbitraries.longs().between(10, 1_000_000_000);
        assertThat(range.sampleStream(1).limit(2_000)).contains(10L, 1_000_000_000L);
        assertThat(range.withoutEdgeCases().sampleStream(1).limit(2_000)).doesNotContain(1_000_000_000L);
    }

    @Test
    void weightsUniqueElementsAndShufflesHold() {
        var weighted = Arbitraries.frequency(Tuple.of(9, "often"), Tuple.of(1, "seldom"));
        assertThat(weighted.sampleStream(1)
                        .limit(10_000)
                        .filter("seldom"::equals)
                        .count())
                .isBetween(800L, 1_200L);
        var unique = Arbitraries.integers().between(1, 5).list().ofSize(5).uniqueElements(n -> n);
        assertThat(unique.sampleStream(1).limit(100))
                .allSatisfy(list -> assertThat(list).containsExactlyInAnyOrder(1, 2, 3, 4, 5));
        var shuffled = Arbitraries.shuffle(LongStream.rangeClosed(1, 6).boxed().toList());
        assertThat(shuffled.sampleStream(1).limit(100))
                .allSatisfy(list -> assertThat(list).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L, 6L));
        assertThat(shuffled.sampleStream(1).limit(100).distinct().count()).isGreaterThan(50);
    }

    private static void run(String property) throws Throwable {
        run(new Fixtures(), property);
    }

    private static void run(Fixtures fixtures, String property) throws Throwable {
        for (var method : Fixtures.class.getDeclaredMethods()) {
            if (method.getName().equals(property)) {
                method.setAccessible(true);
                PropertyRunner.run(method, fixtures);
                return;
            }
        }
        throw new IllegalArgumentException(property);
    }

    enum Side {
        LEFT,
        RIGHT
    }

    /** The properties the tests above run, some failing on purpose: never run as tests themselves. */
    @Disabled("run by PropertyRunnerTest's tests")
    @SuppressWarnings("unused")
    static class Fixtures {

        final List<Long> ten = new ArrayList<>();
        final List<Long> twenty = new ArrayList<>();
        final List<Boolean> flags = new ArrayList<>();
        final List<Side> sides = new ArrayList<>();

        @Provide
        Arbitrary<Long> amounts() {
            return Arbitraries.longs().between(0, 100_000_000);
        }

        @Provide
        Arbitrary<List<Integer>> lists() {
            return Arbitraries.integers().between(0, 50).list().ofMaxSize(20);
        }

        @Provide
        Arbitrary<Integer> fromFive() {
            return Arbitraries.integers().between(5, 90);
        }

        @Provide
        Arbitrary<List<Integer>> pairsFromSeven() {
            return Arbitraries.integers().between(7, 90).list().ofMinSize(2).ofMaxSize(9);
        }

        @Property(tries = 1_000)
        void failsFromAThousand(@ForAll("amounts") long amount) {
            if (amount >= 1_000) {
                throw new AssertionError(amount + " is a thousand or more");
            }
        }

        @Property(tries = 1_000, seed = "4173273444317369213")
        void failsFromAThousandSeeded(@ForAll("amounts") long amount) {
            if (amount >= 1_000) {
                throw new AssertionError(amount + " is a thousand or more");
            }
        }

        @Property(tries = 5_000, seed = "1")
        void failsNearMax(@ForAll("amounts") long amount) {
            if (amount >= 99_999_990) {
                throw new AssertionError(amount + " is near max");
            }
        }

        @Property(tries = 1_000)
        void failsWithThreeElements(@ForAll("lists") List<Integer> list) {
            if (list.size() >= 3) {
                throw new AssertionError(list + " holds three or more");
            }
        }

        @Property(tries = 100)
        void alwaysFails(@ForAll("fromFive") int number, @ForAll("pairsFromSeven") List<Integer> pairs) {
            throw new AssertionError("fails whatever is drawn");
        }

        @Property(tries = 10, seed = "42")
        void recordsTenTries(@ForAll("amounts") long amount) {
            ten.add(amount);
        }

        @Property(tries = 20, seed = "42")
        void recordsTwentyTries(@ForAll("amounts") long amount) {
            twenty.add(amount);
        }

        @Property(tries = 100)
        void assumesTooMuch(@ForAll("amounts") long amount) {
            Assume.that(amount < 0);
        }

        @Property(tries = 100)
        void drawsABooleanAndAnEnum(@ForAll boolean flag, @ForAll Side side) {
            flags.add(flag);
            sides.add(side);
        }
    }
}
