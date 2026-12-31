package com.jagsits.financial.common.specification.property;

/**
 * A whole number drawn from a range, the draw every number arbitrary shares. One time in {@link #EDGE_ONE_IN} it's one
 * of the range's edge cases (its ends, and nil and one either side of it where the range holds them), unless the draw
 * is without them. Otherwise a range of up to {@link #SMALL} numbers gives each as often; a wider one gives each size of
 * number as often (as many below a hundred as between a million and two), counted from nil, or from the end nearest it:
 * an amount is then as often a few dollars as a few hundred thousand. A choice of nil is the number nearest nil.
 */
final class Whole {

    static final int EDGE_ONE_IN = 20;
    static final long SMALL = 1_000;

    private Whole() {}

    static long draw(Source source, long min, long max, boolean uniform) {
        if (min > max) {
            throw new IllegalArgumentException("no number from " + min + " to " + max);
        }
        long nearest = Math.clamp(0, min, max);
        long above = Math.subtractExact(max, nearest);
        long below = Math.subtractExact(nearest, min);
        long others = Math.addExact(above, below);
        if (others == 0) {
            return nearest;
        }
        if (source.drawEdgeCase(EDGE_ONE_IN)) {
            long value = edgeCase(source, min, max);
            recordCanonical(source, value, nearest, above, below, uniform || others < SMALL);
            return value;
        }
        if (uniform || others < SMALL) {
            return byDistance(source.next(others + 1), nearest, above, below);
        }
        long farthest = Math.max(above, below);
        int sizes = Long.SIZE - Long.numberOfLeadingZeros(farthest);
        int size = (int) source.next(sizes + 1L);
        if (size == 0) {
            return nearest;
        }
        // The size's numbers, 2^(size - 1) up to 2^size, as far as the range goes.
        long smallest = 1L << (size - 1);
        long distance = smallest + source.next(Math.min(smallest, farthest - smallest + 1));
        boolean up = distance <= above && (distance > below || source.next(2) == 0);
        return up ? nearest + distance : nearest - distance;
    }

    /**
     * Records the exact choices that replay to {@code value} on the normal path, so an edge case (such as {@code max})
     * shrinks cleanly through the same binary search as any other draw.
     */
    private static void recordCanonical(
            Source source, long value, long nearest, long above, long below, boolean byDistance) {
        long diff = value - nearest;
        long dist = Math.abs(diff);
        if (byDistance) {
            if (dist == 0) {
                source.record(0);
                return;
            }
            long both = Math.min(above, below);
            if (dist <= both) {
                source.record(diff > 0 ? 2 * dist - 1 : 2 * dist);
            } else {
                source.record(dist + both);
            }
            return;
        }
        if (dist == 0) {
            source.record(0);
            return;
        }
        int size = Long.SIZE - Long.numberOfLeadingZeros(dist);
        long smallest = 1L << (size - 1);
        source.record(size);
        source.record(dist - smallest);
        if (dist <= above && dist <= below) {
            source.record(diff > 0 ? 0L : 1L);
        }
    }

    /** The {@code choice}th number from {@code nearest}: it, then one above, one below, two above, as far as each goes. */
    private static long byDistance(long choice, long nearest, long above, long below) {
        long both = Math.min(above, below);
        if (choice <= 2 * both) {
            return choice % 2 == 1 ? nearest + (choice + 1) / 2 : nearest - choice / 2;
        }
        long distance = choice - both;
        return above > below ? nearest + distance : nearest - distance;
    }

    private static long edgeCase(Source source, long min, long max) {
        long[] all = {min, max, 0, 1, -1, min + 1, max - 1};
        long[] held = new long[all.length];
        int count = 0;
        for (long candidate : all) {
            if (candidate >= min && candidate <= max) {
                held[count++] = candidate;
            }
        }
        return held[source.randomIndex(count)];
    }
}
