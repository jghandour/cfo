package com.jagsits.financial.common.specification.property;

/** Draws held together: a weight with what it weighs ({@link Arbitraries#frequencyOf}), or a combination's parts. */
public final class Tuple {

    private Tuple() {}

    public static <A, B> Tuple2<A, B> of(A first, B second) {
        return new Tuple2<>(first, second);
    }

    public static <A, B, C> Tuple3<A, B, C> of(A first, B second, C third) {
        return new Tuple3<>(first, second, third);
    }

    public static <A, B, C, D> Tuple4<A, B, C, D> of(A first, B second, C third, D fourth) {
        return new Tuple4<>(first, second, third, fourth);
    }

    public static <A, B, C, D, E> Tuple5<A, B, C, D, E> of(A first, B second, C third, D fourth, E fifth) {
        return new Tuple5<>(first, second, third, fourth, fifth);
    }

    // Each component is named for its accessor, get1() to get5().

    public record Tuple2<A, B>(A get1, B get2) {}

    public record Tuple3<A, B, C>(A get1, B get2, C get3) {}

    public record Tuple4<A, B, C, D>(A get1, B get2, C get3, D get4) {}

    public record Tuple5<A, B, C, D, E>(A get1, B get2, C get3, D get4, E get5) {}
}
