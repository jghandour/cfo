package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A miss within its measure's tolerance settles, though each still aims for its stop: no change at all, a cent being
 * the least there is.
 *
 * @param measure what {@code missed} measures: the solver's own
 * @param missed  how far from settled it stopped, in its measure; zero when it reached it
 */
@Builder(toBuilder = true)
public record Convergence(
        Measure measure, int steps, int limit, @Planner Money missed) {

    public Convergence {
        requireNonNull(measure);
        requireNonNull(missed);
    }

    @RequiredArgsConstructor
    public enum Measure {
        /**
         * How far the last step's value was from the target ({@link Root}): under a dollar settles, what's left (a few
         * cents' jump in taxable income where the dividends' mix shifts) changing tax by cents.
         */
        OFF_TARGET(Money.ZERO, Money.of(1)),
        /**
         * What the last round still changed ({@link FixedPoint}): under a dollar settles, a payment cents from settled.
         */
        LAST_CHANGE(Money.ZERO, Money.of(1)),
        /**
         * What the last round still changed ({@link FixedPoint#exactly}): a round settles on no change, the figure being
         * one the law fixes exactly; a miss settles only where it does.
         */
        NO_CHANGE(Money.ZERO, Money.CENT),
        /**
         * How much better unexplored ranges could still be ({@link Optimum}, {@link Convex}): under a dollar settles,
         * cents still at stake.
         */
        UNEXPLORED(Money.ZERO, Money.of(1)),
        /** Nothing ({@link Choice}): every value is tried, so it always settles. */
        EVERY_VALUE(Money.ZERO, Money.CENT);

        /** What a round may still change and settle: read by {@link FixedPoint} only. */
        @SuppressWarnings("ImmutableEnumChecker") // a Money is immutable, though not annotated so
        private final Money stop;

        @SuppressWarnings("ImmutableEnumChecker") // a Money is immutable, though not annotated so
        private final Money tolerance;

        public boolean settles(Money changed) {
            return !changed.abs().isGreaterThan(stop);
        }
    }

    /** No search ran (no split searched, no limit searched). */
    public static final Convergence NONE = settledIn(Measure.UNEXPLORED, 0, 0);

    static Convergence settledIn(Measure measure, int steps, int limit) {
        return Convergence.builder()
                .measure(measure)
                .steps(steps)
                .limit(limit)
                .missed(Money.ZERO)
                .build();
    }

    static Convergence stoppedShort(Measure measure, int limit, Money missed) {
        return Convergence.builder()
                .measure(measure)
                .steps(limit)
                .limit(limit)
                .missed(missed)
                .build();
    }

    public boolean settled() {
        return missed.compareTo(measure.tolerance) < 0;
    }
}
