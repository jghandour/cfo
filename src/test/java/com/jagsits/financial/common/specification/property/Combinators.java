package com.jagsits.financial.common.specification.property;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Several arbitraries' draws made into one, each drawn in the order given: {@code combine(a, b).as((x, y) -> ...)} what
 * the function makes of them, {@code flatAs} a draw from the arbitrary it makes.
 */
public final class Combinators {

    private Combinators() {}

    public static <A, B> Combinator2<A, B> combine(Arbitrary<A> a, Arbitrary<B> b) {
        return new Combinator2<>(a, b);
    }

    public static <A, B, C> Combinator3<A, B, C> combine(Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c) {
        return new Combinator3<>(a, b, c);
    }

    public static <A, B, C, D> Combinator4<A, B, C, D> combine(
            Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c, Arbitrary<D> d) {
        return new Combinator4<>(a, b, c, d);
    }

    public static <A, B, C, D, E> Combinator5<A, B, C, D, E> combine(
            Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c, Arbitrary<D> d, Arbitrary<E> e) {
        return new Combinator5<>(a, b, c, d, e);
    }

    public static <A, B, C, D, E, F> Combinator6<A, B, C, D, E, F> combine(
            Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c, Arbitrary<D> d, Arbitrary<E> e, Arbitrary<F> f) {
        return new Combinator6<>(a, b, c, d, e, f);
    }

    public static <A, B, C, D, E, F, G> Combinator7<A, B, C, D, E, F, G> combine(
            Arbitrary<A> a,
            Arbitrary<B> b,
            Arbitrary<C> c,
            Arbitrary<D> d,
            Arbitrary<E> e,
            Arbitrary<F> f,
            Arbitrary<G> g) {
        return new Combinator7<>(a, b, c, d, e, f, g);
    }

    public static <A, B, C, D, E, F, G, H> Combinator8<A, B, C, D, E, F, G, H> combine(
            Arbitrary<A> a,
            Arbitrary<B> b,
            Arbitrary<C> c,
            Arbitrary<D> d,
            Arbitrary<E> e,
            Arbitrary<F> f,
            Arbitrary<G> g,
            Arbitrary<H> h) {
        return new Combinator8<>(a, b, c, d, e, f, g, h);
    }

    /** One draw from each of {@code arbitraries}, in order. */
    public static <T> ListCombinator<T> combine(List<Arbitrary<T>> arbitraries) {
        return new ListCombinator<>(List.copyOf(arbitraries));
    }

    public record ListCombinator<T>(List<Arbitrary<T>> arbitraries) {

        public <R> Arbitrary<R> as(Function<List<T>, R> combined) {
            return source -> {
                var draws = new ArrayList<T>(arbitraries.size());
                for (var arbitrary : arbitraries) {
                    draws.add(arbitrary.draw(source));
                }
                return combined.apply(draws);
            };
        }
    }

    @FunctionalInterface
    public interface F2<A, B, R> {
        R apply(A a, B b);
    }

    public record Combinator2<A, B>(Arbitrary<A> a, Arbitrary<B> b) {

        public <R> Arbitrary<R> as(F2<A, B, R> combined) {
            return source -> combined.apply(a.draw(source), b.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F2<A, B, Arbitrary<R>> combined) {
            return source -> combined.apply(a.draw(source), b.draw(source)).draw(source);
        }
    }

    @FunctionalInterface
    public interface F3<A, B, C, R> {
        R apply(A a, B b, C c);
    }

    public record Combinator3<A, B, C>(Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c) {

        public <R> Arbitrary<R> as(F3<A, B, C, R> combined) {
            return source -> combined.apply(a.draw(source), b.draw(source), c.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F3<A, B, C, Arbitrary<R>> combined) {
            return source -> combined.apply(a.draw(source), b.draw(source), c.draw(source))
                    .draw(source);
        }
    }

    @FunctionalInterface
    public interface F4<A, B, C, D, R> {
        R apply(A a, B b, C c, D d);
    }

    public record Combinator4<A, B, C, D>(Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c, Arbitrary<D> d) {

        public <R> Arbitrary<R> as(F4<A, B, C, D, R> combined) {
            return source -> combined.apply(a.draw(source), b.draw(source), c.draw(source), d.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F4<A, B, C, D, Arbitrary<R>> combined) {
            return source -> combined.apply(a.draw(source), b.draw(source), c.draw(source), d.draw(source))
                    .draw(source);
        }
    }

    @FunctionalInterface
    public interface F5<A, B, C, D, E, R> {
        R apply(A a, B b, C c, D d, E e);
    }

    public record Combinator5<A, B, C, D, E>(
            Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c, Arbitrary<D> d, Arbitrary<E> e) {

        public <R> Arbitrary<R> as(F5<A, B, C, D, E, R> combined) {
            return source ->
                    combined.apply(a.draw(source), b.draw(source), c.draw(source), d.draw(source), e.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F5<A, B, C, D, E, Arbitrary<R>> combined) {
            return source -> combined.apply(
                            a.draw(source), b.draw(source), c.draw(source), d.draw(source), e.draw(source))
                    .draw(source);
        }
    }

    @FunctionalInterface
    public interface F6<A, B, C, D, E, F, R> {
        R apply(A a, B b, C c, D d, E e, F f);
    }

    public record Combinator6<A, B, C, D, E, F>(
            Arbitrary<A> a, Arbitrary<B> b, Arbitrary<C> c, Arbitrary<D> d, Arbitrary<E> e, Arbitrary<F> f) {

        public <R> Arbitrary<R> as(F6<A, B, C, D, E, F, R> combined) {
            return source -> combined.apply(
                    a.draw(source), b.draw(source), c.draw(source), d.draw(source), e.draw(source), f.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F6<A, B, C, D, E, F, Arbitrary<R>> combined) {
            return source -> combined.apply(
                            a.draw(source),
                            b.draw(source),
                            c.draw(source),
                            d.draw(source),
                            e.draw(source),
                            f.draw(source))
                    .draw(source);
        }
    }

    @FunctionalInterface
    public interface F7<A, B, C, D, E, F, G, R> {
        R apply(A a, B b, C c, D d, E e, F f, G g);
    }

    public record Combinator7<A, B, C, D, E, F, G>(
            Arbitrary<A> a,
            Arbitrary<B> b,
            Arbitrary<C> c,
            Arbitrary<D> d,
            Arbitrary<E> e,
            Arbitrary<F> f,
            Arbitrary<G> g) {

        public <R> Arbitrary<R> as(F7<A, B, C, D, E, F, G, R> combined) {
            return source -> combined.apply(
                    a.draw(source),
                    b.draw(source),
                    c.draw(source),
                    d.draw(source),
                    e.draw(source),
                    f.draw(source),
                    g.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F7<A, B, C, D, E, F, G, Arbitrary<R>> combined) {
            return source -> combined.apply(
                            a.draw(source),
                            b.draw(source),
                            c.draw(source),
                            d.draw(source),
                            e.draw(source),
                            f.draw(source),
                            g.draw(source))
                    .draw(source);
        }
    }

    @FunctionalInterface
    public interface F8<A, B, C, D, E, F, G, H, R> {
        R apply(A a, B b, C c, D d, E e, F f, G g, H h);
    }

    public record Combinator8<A, B, C, D, E, F, G, H>(
            Arbitrary<A> a,
            Arbitrary<B> b,
            Arbitrary<C> c,
            Arbitrary<D> d,
            Arbitrary<E> e,
            Arbitrary<F> f,
            Arbitrary<G> g,
            Arbitrary<H> h) {

        public <R> Arbitrary<R> as(F8<A, B, C, D, E, F, G, H, R> combined) {
            return source -> combined.apply(
                    a.draw(source),
                    b.draw(source),
                    c.draw(source),
                    d.draw(source),
                    e.draw(source),
                    f.draw(source),
                    g.draw(source),
                    h.draw(source));
        }

        public <R> Arbitrary<R> flatAs(F8<A, B, C, D, E, F, G, H, Arbitrary<R>> combined) {
            return source -> combined.apply(
                            a.draw(source),
                            b.draw(source),
                            c.draw(source),
                            d.draw(source),
                            e.draw(source),
                            f.draw(source),
                            g.draw(source),
                            h.draw(source))
                    .draw(source);
        }
    }
}
