package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Optimum.Levelled;
import com.jagsits.financial.common.solver.Optimum.Shape;
import com.jagsits.financial.common.solver.Optimum.TieOrder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link Optimum#lowestLevelled}: a least that is a plateau, proved and given as its first cent; jumps of any size where
 * the tooth steps; a floor. Each answer is checked against every cent of the range.
 */
class OptimumLevelledTest implements WithAssertions {

    private static final Shape SHAPE = Shape.builder()
            .noise(WorkingMoney.of(new BigDecimal("0.10")))
            .steepest(BigDecimal.ONE)
            .anyJump(true)
            .floor(WorkingMoney.ZERO)
            .build();

    private static final BigDecimal RATE = new BigDecimal("0.40");

    /**
     * A credit at 40% of the claim, written at the cent, capped at $3,000: the tax falls to $2,000 and stays there, the
     * level (the credit taken off) held still across the plateau, which closes whole.
     */
    @Test
    void findsThePlateausFirstCent() {
        Money most = Money.of(10_000);
        Function<Money, Levelled> f = claim -> {
            Money credit = credit(claim).min(Money.of(3_000));
            return levelled(Money.of(5_000).minus(credit), credit, Money.ZERO);
        };

        var solved = solve(f, Money.ZERO, most);

        assertThat(solved.value()).isEqualTo(everyCent(f, Money.ZERO, most));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(solved.convergence().steps()).isLessThan(200);
    }

    /** No tax left from the claim that takes it all: the floor, its first cent. */
    @Test
    void findsTheFirstCentAtTheFloor() {
        Money most = Money.of(10_000);
        Function<Money, Levelled> f = claim -> {
            Money credit = credit(claim);
            return levelled(Money.of(1_000).minus(credit).atLeastZero(), credit.min(Money.of(1_000)), Money.ZERO);
        };

        var solved = solve(f, Money.ZERO, most);

        assertThat(solved.value()).isEqualTo(everyCent(f, Money.ZERO, most));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /**
     * A plateau above the least: the tax falls to a V's point and rises past it to a cap, flat after; the point is the
     * least, the plateau closed.
     */
    @Test
    void findsAVeeBeforeAPlateau() {
        Money most = Money.of(10_000);
        for (Money kink : new Money[] {Money.of("1234.56"), Money.of("2999.99"), Money.of("7000.01")}) {
            Function<Money, Levelled> f = claim -> {
                Money toKink = credit(claim.min(kink));
                Money pastKink = claim.minus(kink)
                        .atLeastZero()
                        .times(new BigDecimal("0.1116"))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money capped = toKink.plus(pastKink).min(Money.of(3_500));
                return levelled(Money.of(5_000).minus(toKink).plus(capped.minus(toKink)), capped, Money.ZERO);
            };

            var solved = solve(f, Money.ZERO, most);

            assertThat(solved.value()).as("kink at %s", kink).isEqualTo(everyCent(f, Money.ZERO, most));
            assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
        }
    }

    /**
     * A jump up of $50 where the tooth steps, the tax falling at 29% either side: the least is the cent before the jump
     * or the range's end, wherever the jump is, the one before it when right next to the least.
     */
    @Test
    void findsTheLeastBeforeAJump() {
        Money most = Money.of(2_000);
        for (Money jump : new Money[] {Money.of("0.01"), Money.of("12.34"), Money.of("172.17"), Money.of("1999.99")}) {
            Function<Money, Levelled> f = claim -> {
                Money base = Money.of(5_000)
                        .minus(claim.times(new BigDecimal("0.29")).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                boolean past = !claim.isLessThan(jump);
                return levelled(past ? base.plus(Money.of(50)) : base, claim, past ? Money.CENT : Money.ZERO);
            };

            var solved = solve(f, Money.ZERO, most);

            assertThat(solved.value()).as("jump at %s", jump).isEqualTo(everyCent(f, Money.ZERO, most));
            assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
        }
    }

    /** Flat throughout at one level: the first cent, one interval closed. */
    @Test
    void findsTheFirstCentOfAFlatFunction() {
        var solved = solve(claim -> levelled(Money.of(700), Money.ZERO, Money.ZERO), Money.of(5), Money.of(9_000));

        assertThat(solved.value()).isEqualTo(Money.of(5));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(solved.convergence().steps()).isLessThanOrEqualTo(Optimum.DEFAULT_GRID_STEPS + 1);
    }

    /** One cent, and a few: each cent worked. */
    @Test
    void walksTinyRanges() {
        Function<Money, Levelled> f = claim -> {
            Money credit = credit(claim);
            return levelled(Money.of(1).minus(credit).atLeastZero(), credit, Money.ZERO);
        };

        assertThat(solve(f, Money.of("2.00"), Money.of("2.00")).value()).isEqualTo(Money.of("2.00"));
        assertThat(solve(f, Money.ZERO, Money.of("0.05")).value())
                .isEqualTo(everyCent(f, Money.ZERO, Money.of("0.05")));
        assertThat(solve(f, Money.of("2.40"), Money.of("2.60")).value())
                .isEqualTo(everyCent(f, Money.of("2.40"), Money.of("2.60")));
    }

    /** A level that turns breaks the caller's premise: the search says it didn't settle. */
    @Test
    void aLevelTurningLeavesItUnsettled() {
        Function<Money, Levelled> f = claim -> {
            Money distance = claim.minus(Money.of(500)).abs();
            return levelled(Money.of(1_000).plus(distance), distance, Money.ZERO);
        };

        var solved = solve(f, Money.ZERO, Money.of(10_000));

        assertThat(solved.convergence().settled()).isFalse();
    }

    /**
     * A level of two figures: a federal credit at 29% capped at $1,000, then a provincial credit at 11.16% capped at
     * $500 less three times the federal credit, so the second figure falls while the first moves and rises only where
     * it holds still. The plateau past both caps closes on the second figure, the first held still, and its first cent
     * is the answer.
     */
    @Test
    void closesAPlateauOnTheSecondFigure() {
        Money most = Money.of(10_000);
        Function<Money, Levelled> f = claim -> {
            Money federal = claim.times(new BigDecimal("0.29"))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(Money.of(1_000));
            Money provincial = claim.times(new BigDecimal("0.1116"))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(Money.of(500));
            return Levelled.builder()
                    .value(Money.of(2_000).minus(federal).minus(provincial).toWorking())
                    .level(List.of(federal, provincial.minus(federal.times(3))))
                    .tooth(Money.ZERO)
                    .build();
        };

        var solved = solve(f, Money.ZERO, most);

        assertThat(solved.value()).isEqualTo(everyCent(f, Money.ZERO, most));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(solved.convergence().steps()).isLessThan(300);
    }

    /** Two cents at one level with different values break the caller's premise: the search says it didn't settle. */
    @Test
    void oneLevelWithTwoValuesLeavesItUnsettled() {
        Function<Money, Levelled> f = claim -> levelled(Money.of(1_000).minus(credit(claim)), Money.ZERO, Money.ZERO);

        var solved = solve(f, Money.ZERO, Money.of(2_000));

        assertThat(solved.convergence().settled()).isFalse();
    }

    /**
     * Ties to the largest: the tax falls to a cap, holds still, and rises past $9,000, the rise a second figure; the
     * answer is the plateau's last cent.
     */
    @Test
    void findsThePlateausLastCentTiedToTheLargest() {
        Money most = Money.of(10_000);
        Function<Money, Levelled> f = claim -> {
            Money capped = credit(claim).min(Money.of(3_000));
            Money rise = claim.minus(Money.of(9_000))
                    .atLeastZero()
                    .times(new BigDecimal("0.10"))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            return Levelled.builder()
                    .value(Money.of(5_000).minus(capped).plus(rise).toWorking())
                    .level(List.of(capped, rise))
                    .tooth(Money.ZERO)
                    .build();
        };

        var solved = solve(
                f,
                Money.ZERO,
                most,
                SHAPE.toBuilder().tieOrder(TieOrder.LARGEST_X).build(),
                2_000);

        Money last = Money.ZERO;
        WorkingMoney least = f.apply(Money.ZERO).value();
        for (Money x = Money.CENT; !x.isGreaterThan(most); x = x.plus(Money.CENT)) {
            WorkingMoney at = f.apply(x).value();
            if (!at.isGreaterThan(least)) {
                last = x;
                least = at;
            }
        }
        assertThat(solved.value()).isEqualTo(last);
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /**
     * A least at the floor over a plateau whose level moves every cent (so no interval closes on it), rising past it:
     * tied to the largest, the plateau's last cent, an interval right of the best at the floor never pruned on it.
     */
    @Test
    void findsTheLastCentAtTheFloorTiedToTheLargest() {
        Money most = Money.of(4_000);
        Function<Money, Levelled> f = x -> Levelled.builder()
                .value(Money.of(-6_000)
                        .plus(x.minus(Money.of(3_000))
                                .atLeastZero()
                                .times(new BigDecimal("0.90"))
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .toWorking())
                .level(List.of(x.negate()))
                .tooth(Money.ZERO)
                .build();

        var solved = solve(
                f,
                Money.ZERO,
                most,
                SHAPE.toBuilder()
                        .anyJump(false)
                        .floor(Money.of(-6_000).toWorking())
                        .tieOrder(TieOrder.LARGEST_X)
                        .build(),
                2_000);

        Money last = Money.ZERO;
        WorkingMoney least = f.apply(Money.ZERO).value();
        for (Money x = Money.CENT; !x.isGreaterThan(most); x = x.plus(Money.CENT)) {
            WorkingMoney at = f.apply(x).value();
            if (!at.isGreaterThan(least)) {
                last = x;
                least = at;
            }
        }
        assertThat(solved.value()).isEqualTo(Money.of(3_000)).isEqualTo(last);
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /**
     * A least at the floor over a plateau whose level moves every cent, rising past it a quarter of a cent a dollar:
     * within the noise for hundreds of dollars, so the slope alone walks them; each unit's floor onward (the least the
     * function can be from it up) prunes them instead, and the answer is the plateau's last cent still.
     */
    @Test
    void aFloorOnwardPrunesASlowRisePastTheBest() {
        Money most = Money.of(4_000);
        BigDecimal rise = new BigDecimal("0.0025");
        Function<Money, Levelled> f = x -> Levelled.builder()
                .value(Money.of(-6_000)
                        .plus(x.minus(Money.of(3_000))
                                .atLeastZero()
                                .times(rise)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .toWorking())
                .level(List.of(x.negate()))
                .tooth(Money.ZERO)
                .build();
        // From x up, the function is never below its exact rise at x less the half cent its rounding takes off.
        Function<Money, Levelled> withFloors = x -> f.apply(x).toBuilder()
                .floorOnward(Money.of(-6_000)
                        .toWorking()
                        .plus(x.minus(Money.of(3_000)).atLeastZero().toWorking().times(rise))
                        .minus(WorkingMoney.of(new BigDecimal("0.005"))))
                .build();
        var shape = SHAPE.toBuilder()
                .anyJump(false)
                .floor(Money.of(-6_000).toWorking())
                .tieOrder(TieOrder.LARGEST_X)
                .build();

        var walked = solve(f, Money.ZERO, most, shape, 100_000);
        var pruned = solve(withFloors, Money.ZERO, most, shape, 100_000);

        Money last = Money.ZERO;
        WorkingMoney least = f.apply(Money.ZERO).value();
        for (Money x = Money.CENT; !x.isGreaterThan(most); x = x.plus(Money.CENT)) {
            WorkingMoney at = f.apply(x).value();
            if (!at.isGreaterThan(least)) {
                last = x;
                least = at;
            }
        }
        assertThat(pruned.value()).isEqualTo(last).isEqualTo(walked.value());
        assertThat(pruned.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(walked.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(pruned.convergence().steps()).isLessThan(walked.convergence().steps() / 10);
    }

    /**
     * The least inside an interval whose right end reports a floor onward above it: the floor bounds the units from that
     * end up, not the interval before it, so the dip is found.
     */
    @Test
    void aFloorOnwardBoundsOnlyTheUnitsFromIt() {
        Money most = Money.of(4_000);
        Money dip = Money.of("1234.56");
        Function<Money, Levelled> f = x -> Levelled.builder()
                .value(Money.of(100)
                        .plus(x.minus(dip).abs().times(RATE).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .toWorking())
                .level(List.of(x))
                .tooth(Money.ZERO)
                // Past the dip the value only rises: from each unit there up, never below its own value.
                .floorOnward(
                        x.isGreaterThan(dip)
                                ? Money.of(100)
                                        .plus(x.minus(dip).times(RATE).toMoney(Precision.CENTS, RoundingMode.FLOOR))
                                        .toWorking()
                                : null)
                .build();

        var solved = solve(f, Money.ZERO, most, SHAPE.toBuilder().anyJump(false).build(), 20_000);

        // The dip's first cent at its value (a cent below it rounds to the same).
        assertThat(solved.value()).isEqualTo(Money.of("1234.55")).isEqualTo(everyCent(f, Money.ZERO, most));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /**
     * A floor onward equal to the best right of it, tied to the largest: a later unit at the best is still found, the
     * floor pruning nothing a tie could be in.
     */
    @Test
    void aFloorOnwardAtTheBestKeepsALaterTie() {
        Money most = Money.of(6_000);
        Money tie = Money.of("5000.00");
        Function<Money, Levelled> f = x -> {
            boolean atBest = (!x.isLessThan(Money.of(1_000)) && !x.isGreaterThan(Money.of(2_000))) || x.equals(tie);
            Money value = atBest ? Money.ZERO : Money.of(5);
            return Levelled.builder()
                    .value(value.toWorking())
                    .level(List.of(x))
                    // A step where the value jumps, the tooth moving one way.
                    .tooth(Money.CENT.times(Stream.of(Money.of(1_000), Money.of("2000.01"), tie, Money.of("5000.01"))
                            .filter(edge -> !x.isLessThan(edge))
                            .count()))
                    .floorOnward(WorkingMoney.ZERO)
                    .build();
        };

        var solved = solve(
                f,
                Money.ZERO,
                most,
                SHAPE.toBuilder().tieOrder(TieOrder.LARGEST_X).build(),
                100_000);

        assertThat(solved.value()).isEqualTo(tie);
    }

    /** A value below a floor onward reported before it: the caller's premise fails, and the search says it's unsettled. */
    @Test
    void aFloorOnwardThatFailsLeavesItUnsettled() {
        Function<Money, Levelled> f = x -> Levelled.builder()
                .value(Money.of(1_000).minus(credit(x)).toWorking())
                .level(List.of(x.negate()))
                .tooth(Money.ZERO)
                // Claims the value never falls below $900 from each unit up, which a claim past $250 breaks.
                .floorOnward(Money.of(900).toWorking())
                .build();

        var solved = solve(
                f,
                Money.ZERO,
                Money.of(10_000),
                SHAPE.toBuilder().anyJump(false).build(),
                2_000);

        assertThat(solved.convergence().missed().isPositive()).isTrue();
    }

    /** Jumps of any size and no floor: an interval the tooth steps in is split, never pruned, to the jump's cent. */
    @Test
    void findsTheLeastBeforeAJumpWithoutAFloor() {
        Money most = Money.of(2_000);
        Money jump = Money.of("172.17");
        Function<Money, Levelled> f = claim -> {
            Money base = Money.of(5_000)
                    .minus(claim.times(new BigDecimal("0.29")).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            boolean past = !claim.isLessThan(jump);
            return levelled(past ? base.plus(Money.of(50)) : base, claim, past ? Money.CENT : Money.ZERO);
        };

        var solved = solve(f, Money.ZERO, most, SHAPE.toBuilder().floor(null).build(), 2_000);

        assertThat(solved.value()).isEqualTo(everyCent(f, Money.ZERO, most));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /** Run out of evaluations, the search says how much lower what it left could be. */
    @Test
    void runningOutSaysWhatIsLeft() {
        Function<Money, Levelled> f = claim -> {
            Money distance = claim.minus(Money.of("4321.09")).abs();
            return levelled(Money.of(1_000).plus(credit(distance)), claim, Money.ZERO);
        };

        var solved = solve(f, Money.ZERO, Money.of(10_000), SHAPE, 20);

        assertThat(solved.convergence().steps()).isEqualTo(20);
        assertThat(solved.convergence().missed().isPositive()).isTrue();
    }

    /**
     * Anchored search elects the best anchor without cent-walking when no point beats {@code anchor - within}.
     */
    @Test
    void anchoredElectsBestAnchorWhenNoPointBeatsThreshold() {
        Money most = Money.of(10);
        // Tiny $0.03 dip around $5, well within the $0.50 band around the $0 / $10 anchors.
        Function<Money, Levelled> f = claim -> {
            Money distance = claim.minus(Money.of(5)).abs();
            Money dip = distance.isLessThan(Money.of("0.10")) ? Money.of("0.03") : Money.ZERO;
            return levelled(Money.of(1_000).minus(dip), claim, Money.ZERO);
        };

        var unanchored = solve(f, Money.ZERO, most);
        var anchored = Optimum.lowestLevelledAnchored(
                f,
                Optimum.Anchoring.builder()
                        .anchors(List.of(Money.ZERO, most))
                        .within(WorkingMoney.of(new BigDecimal("0.50")))
                        .build(),
                Money.ZERO,
                most,
                SHAPE,
                2_000);

        assertThat(anchored.value()).isEqualTo(Money.ZERO);
        assertThat(anchored.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(anchored.convergence().steps())
                .isLessThan(unanchored.convergence().steps() / 10);
    }

    /**
     * When a point strictly beats {@code anchor - within}, anchored search transitions cleanly to the exact cent minimum.
     */
    @Test
    void anchoredFindsExactOptimumWhenPointBeatsThreshold() {
        Money most = Money.of(10_000);
        Money dip = Money.of("4321.09");
        Function<Money, Levelled> f = claim -> {
            Money distance = claim.minus(dip).abs();
            return levelled(Money.of(1_000).plus(credit(distance)), claim, Money.ZERO);
        };

        var anchored = Optimum.lowestLevelledAnchored(
                f,
                Optimum.Anchoring.builder()
                        .anchors(List.of(Money.ZERO, most))
                        .within(WorkingMoney.of(new BigDecimal("1.00")))
                        .build(),
                Money.ZERO,
                most,
                SHAPE,
                2_000);

        assertThat(anchored.value()).isEqualTo(everyCent(f, Money.ZERO, most));
        assertThat(anchored.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /** Ties among anchors honour {@link TieOrder}. */
    @Test
    void anchoredBreaksTiesAmongAnchorsByTieOrder() {
        Money most = Money.of(5_000);
        Function<Money, Levelled> flat = claim -> levelled(Money.of(700), Money.ZERO, Money.ZERO);

        var anchoring = Optimum.Anchoring.builder()
                .anchors(List.of(Money.ZERO, most))
                .within(WorkingMoney.of(new BigDecimal("0.50")))
                .build();
        var smallest = Optimum.lowestLevelledAnchored(
                flat,
                anchoring,
                Money.ZERO,
                most,
                SHAPE.toBuilder().tieOrder(TieOrder.SMALLEST_X).build(),
                500);
        var largest = Optimum.lowestLevelledAnchored(
                flat,
                anchoring,
                Money.ZERO,
                most,
                SHAPE.toBuilder().tieOrder(TieOrder.LARGEST_X).build(),
                500);

        assertThat(smallest.value()).isEqualTo(Money.ZERO);
        assertThat(largest.value()).isEqualTo(most);
        assertThat(smallest.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(largest.convergence().missed()).isEqualTo(Money.ZERO);
    }

    private Solved<Money> solve(Function<Money, Levelled> f, Money low, Money high) {
        return solve(f, low, high, SHAPE, 2_000);
    }

    private Solved<Money> solve(Function<Money, Levelled> f, Money low, Money high, Shape shape, int limit) {
        Set<Money> seen = new HashSet<>();
        return Optimum.lowestLevelled(
                x -> {
                    assertThat(seen.add(x)).as("cached %s", x).isTrue();
                    return f.apply(x);
                },
                low,
                high,
                shape,
                limit);
    }

    private static Money everyCent(Function<Money, Levelled> f, Money low, Money high) {
        Money best = low;
        WorkingMoney least = f.apply(low).value();
        for (Money x = low.plus(Money.CENT); !x.isGreaterThan(high); x = x.plus(Money.CENT)) {
            WorkingMoney at = f.apply(x).value();
            if (at.isLessThan(least)) {
                best = x;
                least = at;
            }
        }
        return best;
    }

    private static Money credit(Money claim) {
        return claim.times(RATE).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Levelled levelled(Money value, Money level, Money tooth) {
        return Levelled.builder()
                .value(value.toWorking())
                .level(List.of(level))
                .tooth(tooth)
                .build();
    }
}
