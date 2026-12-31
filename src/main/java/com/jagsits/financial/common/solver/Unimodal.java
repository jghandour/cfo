package com.jagsits.financial.common.solver;

import java.util.List;
import java.util.function.BiPredicate;

/**
 * Over points taken to rise to one best and fall: a Fibonacci search (golden-section on whole points), narrowing them by
 * comparing two at a time. Where they don't rise and fall once, it settles in a window about a local best.
 */
public final class Unimodal {

    private Unimodal() {}

    /**
     * The window of at most three points the best is in: the probes narrow the points to it, each narrowing keeping one
     * probe for the next, so it compares one new point a step. Past the last point is below every point.
     *
     * @param ranksAbove whether the first point ranks above the second
     */
    public static <T> List<T> window(List<T> points, BiPredicate<T, T> ranksAbove) {
        int from = 0;
        int k = fibonacciIndex(points.size() - 1L);
        while (k > 3) {
            int lower = from + fibonacci(k - 2);
            int upper = from + fibonacci(k - 1);
            // Past the last point is below every point.
            if (upper < points.size() && ranksAbove.test(points.get(upper), points.get(lower))) {
                from = lower;
            }
            k--;
        }
        return points.subList(from, Math.min(from + fibonacci(k), points.size() - 1) + 1);
    }

    /** The smallest k with fibonacci(k) at least n: {@link #window} over n + 1 points compares k - 3 times at most. */
    public static int fibonacciIndex(long n) {
        int k = 1;
        while (fibonacci(k) < n) {
            k++;
        }
        return k;
    }

    /** fibonacci(1) = fibonacci(2) = 1. */
    private static int fibonacci(int k) {
        int a = 1;
        int b = 1;
        for (int j = 2; j < k; j++) {
            int next = Math.addExact(a, b);
            a = b;
            b = next;
        }
        return b;
    }
}
