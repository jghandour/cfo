package com.jagsits.financial.common.specification.property;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** A builder filled a draw at a time: {@code withBuilder(X::builder).use(amounts).in((b, v) -> b.amount(v))...build(...)}. */
public final class Builders {

    private Builders() {}

    public static <B> BuilderCombinator<B> withBuilder(Supplier<B> builder) {
        return new BuilderCombinator<>(builder, List.of());
    }

    /** A builder and the draws that fill it, in order. */
    public static final class BuilderCombinator<B> {

        private final Supplier<B> builder;
        private final List<BiFunction<B, Source, B>> steps;

        private BuilderCombinator(Supplier<B> builder, List<BiFunction<B, Source, B>> steps) {
            this.builder = builder;
            this.steps = steps;
        }

        public <T> Use<B, T> use(Arbitrary<T> arbitrary) {
            return new Use<>(this, arbitrary);
        }

        /** What {@code built} makes of the builder once every draw is in. */
        public <R> Arbitrary<R> build(Function<B, R> built) {
            return source -> {
                B filled = builder.get();
                for (var step : steps) {
                    filled = step.apply(filled, source);
                }
                return built.apply(filled);
            };
        }
    }

    /** A draw waiting for where it goes in the builder. */
    public static final class Use<B, T> {

        private final BuilderCombinator<B> combinator;
        private final Arbitrary<T> arbitrary;

        private Use(BuilderCombinator<B> combinator, Arbitrary<T> arbitrary) {
            this.combinator = combinator;
            this.arbitrary = arbitrary;
        }

        public BuilderCombinator<B> in(BiFunction<B, T, B> setter) {
            var steps = new ArrayList<>(combinator.steps);
            steps.add((builder, source) -> setter.apply(builder, arbitrary.draw(source)));
            return new BuilderCombinator<>(combinator.builder, steps);
        }
    }
}
