package com.jagsits.financial.common.specification.property;

import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * What a property's parameter is drawn from: a value for each run of a {@link Source}'s choices. Built from
 * {@link Arbitraries} and {@link Combinators}, and combined with the methods here.
 */
@FunctionalInterface
public interface Arbitrary<T> {

    /** How many draws a {@link #filter} or a list of unique elements may refuse in a row. */
    int MISSES = 10_000;

    T draw(Source source);

    default <U> Arbitrary<U> map(Function<T, U> mapper) {
        return source -> mapper.apply(draw(source));
    }

    /** A draw from the arbitrary {@code mapper} makes of this one's draw. */
    default <U> Arbitrary<U> flatMap(Function<T, Arbitrary<U>> mapper) {
        return source -> mapper.apply(draw(source)).draw(source);
    }

    /** The draws {@code kept} accepts: drawn again until one is. */
    default Arbitrary<T> filter(Predicate<T> kept) {
        return source -> {
            for (int miss = 0; miss < MISSES; miss++) {
                T value = draw(source);
                if (kept.test(value)) {
                    return value;
                }
            }
            throw new IllegalStateException("a filter refused " + MISSES + " draws in a row");
        };
    }

    /** Null with {@code probability}, else a draw. */
    default Arbitrary<@Nullable T> injectNull(double probability) {
        long nulls = Math.round(probability * 1_000_000);
        return source -> source.next(1_000_000) >= 1_000_000 - nulls ? null : draw(source);
    }

    /** Lists of draws, from none to {@link ListArbitrary#DEFAULT_MOST} of them until sized. */
    default ListArbitrary<T> list() {
        return new ListArbitrary<>(this, 0, ListArbitrary.DEFAULT_MOST, null);
    }

    /** Sets of distinct draws, from none to {@link ListArbitrary#DEFAULT_MOST} of them until sized. */
    default SetArbitrary<T> set() {
        return new SetArbitrary<>(list().uniqueElements(value -> value));
    }

    /** The same draws with no number beneath them taken from its range's edge cases. */
    default Arbitrary<T> withoutEdgeCases() {
        return source -> source.withoutEdgeCases(() -> draw(source));
    }

    /** Draws without end, on a random seed of their own: a survey's, outside any property. */
    default Stream<T> sampleStream() {
        return sampleStream(new SplittableRandom().nextLong());
    }

    /** Draws without end, the same ones for the same {@code seed}. */
    default Stream<T> sampleStream(long seed) {
        var random = new SplittableRandom(seed);
        return Stream.generate(() -> draw(Source.random(random.split(), true)));
    }

    /** The one draw of {@code seed}. */
    default T sample(long seed) {
        return draw(Source.random(new SplittableRandom(seed), true));
    }
}
