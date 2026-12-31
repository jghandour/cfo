package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class DefaultPensionSplitSearchTest implements WithAssertions {

    /** Two returns' line noise of $0.10 each, as a couple's. */
    private static final WorkingMoney NOISE = WorkingMoney.of(new BigDecimal("0.20"));

    private final PensionSplitSearch search = new DefaultPensionSplitSearch();

    private static PensionSplitSearch.Piece piece(String low, String high) {
        return PensionSplitSearch.Piece.builder()
                .low(Money.of(low))
                .high(Money.of(high))
                .build();
    }

    private static PensionSplitSearch.CoupleTax tax(Money tax, boolean minimum) {
        return PensionSplitSearch.CoupleTax.builder()
                .tax(tax)
                .giverMinimumTax(minimum)
                .receiverMinimumTax(false)
                .build();
    }

    /**
     * A fallback piece rising a dollar a dollar from $5,000 above the other piece's least: its slope bound proves every
     * cent of it above that, so its two ends are all it files; the least is the convex piece's kink.
     */
    @Test
    void aFallbackPieceItsSlopeBoundProvesAboveTheLeastIsNotSearched() {
        var filed = new TreeSet<Money>();
        Function<Money, PensionSplitSearch.CoupleTax> f = s -> {
            filed.add(s);
            Money convex = Money.of(1_000)
                    .plus(Money.of(2_000)
                            .minus(s)
                            .abs()
                            .times(Rate.of("0.2"))
                            .toMoney(Money.CENT, RoundingMode.HALF_UP));
            return tax(
                    s.isLessThan(Money.of(10_000)) ? convex : Money.of(6_000).plus(s.minus(Money.of(10_000))), false);
        };
        var fallback = PensionSplitSearch.Piece.builder()
                .low(Money.of(10_000))
                .high(Money.of(30_000))
                .fallback(PensionSplitSearch.Fallback.builder()
                        .steepest(BigDecimal.ONE)
                        .floor(Money.ZERO)
                        .build())
                .build();
        var chosen = search.lowest(List.of(piece("0", "9999.99"), fallback), NOISE, f);

        assertThat(chosen.value()).isBetween(Money.of("1999.90"), Money.of("2000.00"));
        assertThat(chosen.convergence().settled()).isTrue();
        assertThat(filed.tailSet(Money.of(10_000))).containsExactly(Money.of(10_000), Money.of(30_000));
    }

    /** A flat least a cut falls inside: the chosen split is the smallest of the least, in the piece left of the cut. */
    @Test
    void aFlatLeastSplitByACutGivesItsSmallestSplitInTheLeftPiece() {
        Function<Money, PensionSplitSearch.CoupleTax> f = s -> tax(
                s.isLessThan(Money.of(2_000))
                        ? Money.of(1_000)
                                .plus(Money.of(2_000)
                                        .minus(s)
                                        .times(Rate.of("0.2"))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP))
                        : Money.of(1_000),
                false);
        var chosen = search.lowest(List.of(piece("0", "4999.99"), piece("5000", "30000")), NOISE, f);

        assertThat(chosen.value()).isBetween(Money.of("1999.00"), Money.of("2000.00"));
        assertThat(chosen.convergence().settled()).isTrue();
    }

    /**
     * A flat least from $2,000 to $9,000 in one piece, the least's filings near its middle: the first cent within a
     * cent of it is chosen, 7 cents before its start.
     */
    @Test
    void aFlatLeastStartingWellLeftOfTheBestsFilingsGivesItsStart() {
        Function<Money, PensionSplitSearch.CoupleTax> f = s -> tax(
                Money.of(1_000)
                        .plus(Money.of(2_000)
                                .minus(s)
                                .atLeastZero()
                                .times(Rate.of("0.2"))
                                .toMoney(Money.CENT, RoundingMode.HALF_UP))
                        .plus(s.minus(Money.of(9_000))
                                .atLeastZero()
                                .times(Rate.of("0.15"))
                                .toMoney(Money.CENT, RoundingMode.HALF_UP)),
                false);
        var chosen = search.lowest(List.of(piece("0", "15000")), NOISE, f);

        assertThat(chosen.value()).isEqualTo(Money.of("1999.93"));
        assertThat(chosen.convergence().settled()).isTrue();
    }

    /** A jump between two pieces: each convex, the least on the far side of the jump. */
    @Test
    void aJumpBetweenTwoPieces() {
        Function<Money, PensionSplitSearch.CoupleTax> f = s -> tax(
                s.isLessThan(Money.of(10_000))
                        ? Money.of(5_000).minus(s.times(Rate.of("0.1")).toMoney(Money.CENT, RoundingMode.HALF_UP))
                        : Money.of(3_000)
                                .plus(s.minus(Money.of(10_000))
                                        .times(Rate.of("0.1"))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP)),
                false);
        var chosen = search.lowest(List.of(piece("0", "9999.99"), piece("10000", "20000")), NOISE, f);

        assertThat(chosen.value()).isEqualTo(Money.of(10_000));
    }

    /** Minimum tax starting between two cents filed inside one piece: the piece is cut there and searched again. */
    @Test
    void aMinimumTaxSwitchInsideAPieceIsCut() {
        Function<Money, PensionSplitSearch.CoupleTax> f = s -> s.isLessThan(Money.of("7777.77"))
                ? tax(Money.of(4_000).minus(s.times(Rate.of("0.05")).toMoney(Money.CENT, RoundingMode.HALF_UP)), false)
                : tax(Money.of(4_500), true);
        var chosen = search.lowest(List.of(piece("0", "20000")), NOISE, f);

        assertThat(chosen.value()).isLessThan(Money.of("7777.77"));
        assertThat(f.apply(chosen.value()).tax().toWorking())
                .isLessThanOrEqualTo(
                        f.apply(Money.of("7777.76")).tax().toWorking().plus(PensionSplitSearch.margin(NOISE)));
    }

    /** Multi-branch search: finds the global least across ways and prunes a dominated way at its ends. */
    @Test
    void multiBranchFindsGlobalLeastAndPrunesDominatedWay() {
        var dominatedFiled = new TreeSet<Money>();
        var winning = PensionSplitSearch.Branch.builder()
                .pieces(List.of(piece("0", "10000")))
                .coupleTax(s -> tax(
                        Money.of(1_000)
                                .plus(Money.of(3_000)
                                        .minus(s)
                                        .abs()
                                        .times(Rate.of("0.2"))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP)),
                        false))
                .build();
        var dominated = PensionSplitSearch.Branch.builder()
                .pieces(List.of(piece("0", "10000")))
                .coupleTax(s -> {
                    dominatedFiled.add(s);
                    return tax(Money.of(5_000), false);
                })
                .build();
        var chosen = search.lowest(List.of(dominated, winning), NOISE);

        assertThat(chosen.value()).isBetween(Money.of("2999.90"), Money.of("3000.00"));
        assertThat(chosen.convergence().settled()).isTrue();
        // Flat $5,000 way only needs its opening points to prove every cent above $1,000.
        assertThat(dominatedFiled.size()).isLessThanOrEqualTo(5);
    }

    /** Multi-branch tie-breaking: chooses the smallest split attaining the least across overlapping ways. */
    @Test
    void multiBranchTieBreakingChoosesSmallestSplitAcrossOverlappingWays() {
        var rightFlat = PensionSplitSearch.Branch.builder()
                .pieces(List.of(piece("0", "10000")))
                .coupleTax(s -> tax(
                        Money.of(1_000)
                                .plus(Money.of(5_000)
                                        .minus(s)
                                        .atLeastZero()
                                        .times(Rate.of("0.2"))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP)),
                        false))
                .build();
        var leftFlat = PensionSplitSearch.Branch.builder()
                .pieces(List.of(piece("0", "10000")))
                .coupleTax(s -> tax(
                        Money.of(1_000)
                                .plus(Money.of(2_000)
                                        .minus(s)
                                        .atLeastZero()
                                        .times(Rate.of("0.2"))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP))
                                .plus(s.minus(Money.of(4_000))
                                        .atLeastZero()
                                        .times(Rate.of("0.2"))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP)),
                        false))
                .build();
        var chosen = search.lowest(List.of(rightFlat, leftFlat), NOISE);

        assertThat(chosen.value()).isBetween(Money.of("1999.90"), Money.of("2000.00"));
        assertThat(chosen.convergence().settled()).isTrue();
    }
}
