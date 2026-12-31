package com.jagsits.financial.common.specification.property;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/** The arbitraries everything else is built from: fixed values, choices among them, and numbers. */
public final class Arbitraries {

    private Arbitraries() {}

    /** Always {@code value}. */
    public static <T> Arbitrary<T> just(T value) {
        return source -> value;
    }

    /** One of {@code values}, each as often. */
    @SafeVarargs
    public static <T> Arbitrary<T> of(T... values) {
        return of(List.of(values));
    }

    /** One of {@code values}, each as often. */
    public static <T> Arbitrary<T> of(Collection<T> values) {
        var all = List.copyOf(values);
        return source -> all.get((int) source.next(all.size()));
    }

    /** One of {@code type}'s constants, each as often. */
    public static <E extends Enum<E>> Arbitrary<E> of(Class<E> type) {
        return of(type.getEnumConstants());
    }

    /** A draw from one of {@code arbitraries}, each as often. */
    @SafeVarargs
    public static <T> Arbitrary<T> oneOf(Arbitrary<? extends T>... arbitraries) {
        return oneOf(List.of(arbitraries));
    }

    /** A draw from one of {@code arbitraries}, each as often. */
    public static <T> Arbitrary<T> oneOf(Collection<? extends Arbitrary<? extends T>> arbitraries) {
        List<Arbitrary<? extends T>> all = List.copyOf(arbitraries);
        return source -> all.get((int) source.next(all.size())).draw(source);
    }

    /** One of the values, each as often as its weight to the weights' total. */
    @SafeVarargs
    public static <T> Arbitrary<T> frequency(Tuple.Tuple2<Integer, T>... weighted) {
        var all = List.of(weighted);
        return source -> weighed(source, all);
    }

    /** A draw from one of the arbitraries, each as often as its weight to the weights' total. */
    @SafeVarargs
    public static <T> Arbitrary<T> frequencyOf(Tuple.Tuple2<Integer, Arbitrary<T>>... weighted) {
        var all = List.of(weighted);
        return source -> weighed(source, all).draw(source);
    }

    private static <T> T weighed(Source source, List<Tuple.Tuple2<Integer, T>> weighted) {
        long total = 0;
        for (var one : weighted) {
            total += one.get1();
        }
        long choice = source.next(total);
        for (var one : weighted) {
            choice -= one.get1();
            if (choice < 0) {
                return one.get2();
            }
        }
        throw new IllegalStateException("no weight holds the choice");
    }

    /** The arbitrary {@code made} gives, asked for at each draw: one that draws from itself. */
    public static <T> Arbitrary<T> lazy(Supplier<Arbitrary<T>> made) {
        return source -> made.get().draw(source);
    }

    /** {@code values} in any order, each order as often. */
    public static <T> Arbitrary<List<T>> shuffle(List<T> values) {
        return source -> {
            var left = new ArrayList<>(values);
            var shuffled = new ArrayList<T>(left.size());
            while (!left.isEmpty()) {
                shuffled.add(left.remove((int) source.next(left.size())));
            }
            return shuffled;
        };
    }

    public static IntegerArbitrary integers() {
        return new IntegerArbitrary(Integer.MIN_VALUE, Integer.MAX_VALUE, false);
    }

    public static LongArbitrary longs() {
        return new LongArbitrary(-LongArbitrary.WIDEST, LongArbitrary.WIDEST, false);
    }

    public static BigDecimalArbitrary bigDecimals() {
        BigDecimal widest = BigDecimal.valueOf(LongArbitrary.WIDEST, 2);
        return new BigDecimalArbitrary(widest.negate(), widest, 2);
    }
}
