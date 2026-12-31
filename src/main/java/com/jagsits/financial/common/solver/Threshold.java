package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.solver.Convergence.Measure;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The smallest whole unit in a range where a one-way predicate holds (false below, true from it up): binary search
 * ({@code lower_bound}) without a hint, or Bentley–Yao (1976) galloping search from a hint before narrowing the
 * bracket; or the greatest where it holds (true up to it, false above). Evaluations are cached by unit; never throws if
 * the predicate is not one-way. A predicate that isn't one-way gives an answer that depends on the points probed, so
 * each search's probes are its contract: halving the units still open, the middle rounded down ({@link #least}) or up
 * ({@link #greatest}).
 */
public final class Threshold {

    /** Enough halvings for any range of longs: a search over a range given as many never stops short. */
    public static final int EVERY_HALVING = Long.SIZE;

    private Threshold() {}

    /**
     * The smallest unit in {@code [low, high]} where {@code holds} is true. Settles when {@code holds(low)} is true or
     * {@code holds(answer)} is true and {@code holds(answer - 1)} is false; returns {@code high} stopped short when
     * {@code holds(high)} is false, or the tightest known upper bound stopped short when {@code limit} evaluations run
     * out.
     */
    public static Solved<Long> least(long low, long high, LongPredicate holds, int limit) {
        requireRange(low, high);
        if (limit <= 0) {
            return Solved.of(high, Convergence.stoppedShort(Measure.OFF_TARGET, limit, Money.DOLLAR));
        }
        return new Search(holds, limit).binarySearch(low, high, false);
    }

    /**
     * Same as {@link #least(long, long, LongPredicate, int)}, galloping by powers of two from {@code hint} (clamped to
     * {@code [low, high]}) to bracket the transition in {@code O(log |answer - hint|)} evaluations.
     */
    public static Solved<Long> least(long low, long high, LongPredicate holds, long hint, int limit) {
        requireRange(low, high);
        if (limit <= 0) {
            return Solved.of(high, Convergence.stoppedShort(Measure.OFF_TARGET, limit, Money.DOLLAR));
        }
        return new Search(holds, limit).gallop(low, high, Math.clamp(hint, low, high));
    }

    /** Over whole cents. */
    public static Solved<Money> least(Money low, Money high, Predicate<Money> holds, int limit) {
        return Cents.toMoney(least(Cents.of(low), Cents.of(high), x -> holds.test(Cents.toMoney(x)), limit));
    }

    /** Over whole cents, galloping from {@code hint}. */
    public static Solved<Money> least(Money low, Money high, Predicate<Money> holds, Money hint, int limit) {
        return Cents.toMoney(
                least(Cents.of(low), Cents.of(high), x -> holds.test(Cents.toMoney(x)), Cents.of(hint), limit));
    }

    /**
     * {@link #least(long, long, LongPredicate, int)} with {@code holds(high)} taken as true, never tested: probes
     * {@code lo + floor((hi - lo) / 2)} of the units still open, {@code [lo, hi]}. Returns the tightest known upper
     * bound stopped short when {@code limit} evaluations run out.
     */
    public static Solved<Long> leastGivenHigh(long low, long high, LongPredicate holds, int limit) {
        requireRange(low, high);
        return new Search(holds, limit).binarySearch(low, high, true);
    }

    /** Over whole cents. */
    public static Solved<Money> leastGivenHigh(Money low, Money high, Predicate<Money> holds, int limit) {
        return Cents.toMoney(leastGivenHigh(Cents.of(low), Cents.of(high), x -> holds.test(Cents.toMoney(x)), limit));
    }

    /**
     * The greatest unit in {@code [low, high]} where {@code holds} is true, {@code holds(low)} taken as true, never
     * tested: probes {@code lo + ceil((hi - lo) / 2)} of the units still open, {@code [lo, hi]}, so the last probe that
     * held is the answer (or none held, and it is {@code low}). Returns the greatest unit known to hold stopped short
     * when {@code limit} evaluations run out.
     */
    public static Solved<Long> greatest(long low, long high, LongPredicate holds, int limit) {
        requireRange(low, high);
        return new Search(holds, limit).greatest(low, high);
    }

    /** Over whole cents. */
    public static Solved<Money> greatest(Money low, Money high, Predicate<Money> holds, int limit) {
        return Cents.toMoney(greatest(Cents.of(low), Cents.of(high), x -> holds.test(Cents.toMoney(x)), limit));
    }

    /**
     * The greatest unit from nothing where a test holds (nothing taken to hold), searched a step at a time by its
     * caller, who may run the guesses the next steps could take together ({@link #ahead}). Without a hint it doubles
     * from a first guess until a test fails (or the most is reached); from a hint (close to the answer) it tests the
     * hint, then gallops away from it, a step doubling each time, until the answer is between two tests; then halves
     * the gap as {@link #greatest} does. The same answer whenever a test that fails never holds again further up.
     */
    public sealed interface Bracket permits Doubling, GallopingUp, GallopingDown, Halving {

        /** From nothing, {@code first} and then twice the last that held, to {@code most}. */
        static Bracket doubling(long first, long most) {
            return Doubling.builder().found(0).first(first).most(most).build();
        }

        /** From {@code hint}, then a step away from it twice the last, to {@code most}. */
        static Bracket galloping(long hint, long most) {
            if (hint <= 0) {
                return doubling(1, most);
            }
            return GallopingUp.builder().found(0).hint(hint).step(1).most(most).build();
        }

        /** The greatest unit found to hold, nothing before any. */
        long found();

        /** The next unit to test; none once the bracket is settled. */
        OptionalLong findNext();

        Bracket after(long guess, boolean holds);

        /** The guesses the next {@code depth} steps could take, whichever way each test goes, in order. */
        default Set<Long> ahead(int depth) {
            var guesses = new LinkedHashSet<Long>();
            var level = List.of(this);
            for (int i = 0; i < depth; i++) {
                var next = new ArrayList<Bracket>();
                for (var bracket : level) {
                    bracket.findNext().ifPresent(guess -> {
                        guesses.add(guess);
                        next.add(bracket.after(guess, true));
                        next.add(bracket.after(guess, false));
                    });
                }
                level = next;
            }
            return guesses;
        }
    }

    @Builder(toBuilder = true)
    private record Doubling(long found, long first, long most) implements Bracket {

        @Override
        public OptionalLong findNext() {
            if (found >= most) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(found == 0 ? Math.min(first, most) : (found > most - found ? most : found * 2));
        }

        @Override
        public Bracket after(long guess, boolean holds) {
            return holds
                    ? toBuilder().found(guess).build()
                    : Halving.builder().found(found).failed(guess).build();
        }
    }

    /**
     * From a hint, nothing failed yet: the hint first, then up from it, each step twice the last.
     *
     * @param step the next step up
     */
    @Builder(toBuilder = true)
    private record GallopingUp(long found, long hint, long step, long most) implements Bracket {

        @Override
        public OptionalLong findNext() {
            if (found >= most) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(found == 0 ? Math.min(hint, most) : Math.min(found + step, most));
        }

        @Override
        public Bracket after(long guess, boolean holds) {
            if (holds) {
                return toBuilder().found(guess).step(gallop(hint, step, guess)).build();
            }
            if (found == 0) {
                return GallopingDown.builder()
                        .failed(guess)
                        .hint(hint)
                        .step(gallop(hint, step, guess))
                        .build();
            }
            return Halving.builder().found(found).failed(guess).build();
        }
    }

    /**
     * The hint failed and nothing has held since: down from it, each step twice the last, nothing found yet.
     *
     * @param step the next step down
     */
    @Builder(toBuilder = true)
    private record GallopingDown(long failed, long hint, long step) implements Bracket {

        @Override
        public long found() {
            return 0;
        }

        @Override
        public OptionalLong findNext() {
            if (failed <= 1) {
                return OptionalLong.empty();
            }
            long down = failed - step;
            return down > 0 ? OptionalLong.of(down) : Halving.middle(0, failed);
        }

        @Override
        public Bracket after(long guess, boolean holds) {
            return holds
                    ? Halving.builder().found(guess).failed(failed).build()
                    : toBuilder().failed(guess).step(gallop(hint, step, guess)).build();
        }
    }

    /** Between the greatest found to hold and the least found to fail: {@link #greatest}'s halving. */
    @Builder(toBuilder = true)
    private record Halving(long found, long failed) implements Bracket {

        @Override
        public OptionalLong findNext() {
            return failed - found <= 1 ? OptionalLong.empty() : middle(found, failed);
        }

        @Override
        public Bracket after(long guess, boolean holds) {
            return holds
                    ? toBuilder().found(guess).build()
                    : toBuilder().failed(guess).build();
        }

        /** {@link #greatest}'s probe over what's open, {@code [found, failed - 1]}. */
        private static OptionalLong middle(long found, long failed) {
            long middle = found + (failed - found) / 2;
            return middle > found ? OptionalLong.of(middle) : OptionalLong.empty();
        }
    }

    private static long gallop(long hint, long step, long guess) {
        return guess == hint ? 1 : Math.multiplyExact(step, 2);
    }

    private static void requireRange(long low, long high) {
        if (high < low) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Search {

        private final LongPredicate holds;
        private final int limit;
        private final Map<Long, Boolean> evaluationsCache = new HashMap<>();
        private int evaluations;

        private Solved<Long> gallop(long low, long high, long start) {
            if (test(start)) {
                if (start == low) {
                    return settled(low);
                }
                long hi = start;
                long step = 1;
                while (hi > low) {
                    long probe = Long.compareUnsigned(hi - low, step) <= 0 ? low : hi - step;
                    if (!canEvaluate(probe)) {
                        return stoppedShort(hi);
                    }
                    if (!test(probe)) {
                        return binarySearch(probe + 1, hi, true);
                    }
                    hi = probe;
                    if (hi == low) {
                        return settled(low);
                    }
                    step = nextStep(step);
                }
                return settled(low);
            }
            if (start == high) {
                return stoppedShort(high);
            }
            long lo = start;
            long step = 1;
            while (lo < high) {
                long probe = Long.compareUnsigned(high - lo, step) <= 0 ? high : lo + step;
                if (!canEvaluate(probe)) {
                    return stoppedShort(high);
                }
                if (test(probe)) {
                    return binarySearch(lo + 1, probe, true);
                }
                lo = probe;
                if (lo == high) {
                    return stoppedShort(high);
                }
                step = nextStep(step);
            }
            return stoppedShort(high);
        }

        private Solved<Long> binarySearch(long lo, long hi, boolean hiConfirmed) {
            while (lo < hi) {
                long mid = lo + ((hi - lo) >>> 1);
                if (!canEvaluate(mid)) {
                    return stoppedShort(hi);
                }
                if (test(mid)) {
                    hi = mid;
                    hiConfirmed = true;
                } else {
                    lo = mid + 1;
                }
            }
            if (hiConfirmed) {
                return settled(hi);
            }
            if (!canEvaluate(hi)) {
                return stoppedShort(hi);
            }
            return test(hi) ? settled(hi) : stoppedShort(hi);
        }

        private Solved<Long> greatest(long lo, long hi) {
            while (lo < hi) {
                long open = hi - lo;
                long mid = lo + (open >>> 1) + (open & 1);
                if (!canEvaluate(mid)) {
                    return stoppedShort(lo);
                }
                if (test(mid)) {
                    lo = mid;
                } else {
                    hi = mid - 1;
                }
            }
            return settled(lo);
        }

        private boolean canEvaluate(long x) {
            return evaluations < limit || evaluationsCache.containsKey(x);
        }

        private boolean test(long x) {
            Boolean cached = evaluationsCache.get(x);
            if (cached != null) {
                return cached;
            }
            evaluations++;
            boolean result = holds.test(x);
            evaluationsCache.put(x, result);
            return result;
        }

        private Solved<Long> settled(long value) {
            return Solved.of(value, Convergence.settledIn(Measure.OFF_TARGET, evaluations, limit));
        }

        private Solved<Long> stoppedShort(long value) {
            return Solved.of(value, Convergence.stoppedShort(Measure.OFF_TARGET, limit, Money.DOLLAR));
        }

        private static long nextStep(long step) {
            return step <= (Long.MAX_VALUE >>> 1) ? step << 1 : Long.MAX_VALUE;
        }
    }
}
