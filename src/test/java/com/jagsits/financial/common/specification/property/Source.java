package com.jagsits.financial.common.specification.property;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Where an {@link Arbitrary} draws from: a run of choices, each a whole number from nil up to a bound, taken from a
 * seeded random or read back from a run recorded before. Every draw is made of choices alone, so a case is its choices:
 * the same ones give the same case, and fewer or smaller ones a simpler case of the same arbitrary (nil is each
 * choice's simplest), which is how a failing case is shrunk ({@link PropertyRunner}) without leaving what its
 * arbitraries can draw.
 */
public final class Source {

    private final @Nullable SplittableRandom random;
    private final long[] recorded;
    private long[] choices = new long[64];
    private int size;
    private boolean edgeCases;

    private Source(@Nullable SplittableRandom random, long[] recorded, boolean edgeCases) {
        this.random = random;
        this.recorded = recorded;
        this.edgeCases = edgeCases;
    }

    /** Choices taken from {@code random}. */
    static Source random(SplittableRandom random, boolean edgeCases) {
        return new Source(random, new long[0], edgeCases);
    }

    /** The {@code recorded} choices again, each held below its bound, and nil once they run out. */
    static Source replaying(long[] recorded, boolean edgeCases) {
        return new Source(null, recorded, edgeCases);
    }

    /** A whole number from nil up to, not including, {@code bound}. */
    public long next(long bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("a choice among " + bound);
        }
        long choice = random != null
                ? random.nextLong(bound)
                : size < recorded.length ? Math.min(recorded[size], bound - 1) : 0;
        record(choice);
        return choice;
    }

    /** True one time in {@code oneIn}; never at a choice of nil. */
    public boolean oneIn(int oneIn) {
        return next(oneIn) == oneIn - 1;
    }

    boolean isRandom() {
        return random != null;
    }

    /** Whether a random draw picks an edge case; unrecorded so edge cases encode in the range's canonical choices. */
    boolean drawEdgeCase(int oneIn) {
        return random != null && edgeCases && random.nextInt(oneIn) == 0;
    }

    /** Random index in {@code [0, bound)}, unrecorded; caller records the canonical choices for the chosen value. */
    int randomIndex(int bound) {
        if (random == null) {
            throw new IllegalStateException("randomIndex called while replaying");
        }
        return random.nextInt(bound);
    }

    void record(long choice) {
        if (size == choices.length) {
            choices = Arrays.copyOf(choices, size * 2);
        }
        choices[size++] = choice;
    }

    /** Whether a number may be drawn from its range's edge cases ({@link Arbitrary#withoutEdgeCases}). */
    boolean edgeCases() {
        return edgeCases;
    }

    /** What {@code draw} gives with no edge cases drawn beneath it. */
    <T> T withoutEdgeCases(Supplier<T> draw) {
        boolean before = edgeCases;
        edgeCases = false;
        try {
            return draw.get();
        } finally {
            edgeCases = before;
        }
    }

    /** The choices made so far. */
    long[] choices() {
        return Arrays.copyOf(choices, size);
    }
}
