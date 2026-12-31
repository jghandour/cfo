package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.solver.Solved;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** ITA s. 60.03. */
public interface PensionSplitSearch {

    /**
     * The amount moved, over the pieces (together nil to the most that may be split), at which the couple's tax is
     * lowest: of the cents filed, the smallest within a cent of the least, so a flat range (both spouses in one bracket)
     * gives its smallest split; every cent's tax at least the least less the {@link #margin} of {@code noise} (on a
     * piece searched within a slope bound, less {@link #FALLBACK_MARGIN}), and every cent left of the chosen above the
     * least's cent window less it.
     *
     * @param noise the couple's line noise: the two returns' ({@link #RETURN_NOISE} and each one's province's)
     */
    default Solved<Money> lowest(List<Piece> pieces, WorkingMoney noise, Function<Money, CoupleTax> coupleTax) {
        return lowest(pieces, noise, coupleTax, null);
    }

    default Solved<Money> lowest(
            List<Piece> pieces, WorkingMoney noise, Function<Money, CoupleTax> coupleTax, @Nullable Money ceiling) {
        return lowest(
                List.of(Branch.builder().pieces(pieces).coupleTax(coupleTax).build()), noise, ceiling);
    }

    /**
     * {@link #lowest(List, WorkingMoney, Function)} across several ways of claiming: searches every way's pieces
     * together under one global ceiling (so a way that can't hold the least costs its pieces' opening filings), taking
     * the smallest split across all ways within a cent of the least filed.
     */
    default Solved<Money> lowest(List<Branch> branches, WorkingMoney noise) {
        return lowest(branches, noise, null);
    }

    Solved<Money> lowest(List<Branch> branches, WorkingMoney noise, @Nullable Money initialCeiling);

    /**
     * One way of claiming the household's amounts across the split's range: its pieces and its couple-tax objective on
     * that way.
     */
    @Builder(toBuilder = true)
    record Branch(List<Piece> pieces, Function<Money, CoupleTax> coupleTax) {

        public Branch {
            pieces = List.copyOf(pieces);
            requireNonNull(coupleTax);
        }
    }

    /**
     * How far every return's lines move its tax as its income moves: 14.58 half-cents of the income lines, the federal
     * tax's larger branch, the OAS recovery and the province's tax lines once. A province's own programmes add their
     * own ({@code ProvincialTax.lineNoise}).
     */
    WorkingMoney RETURN_NOISE = WorkingMoney.of(new BigDecimal("0.0729"));

    /**
     * What the federal household claims add to a return's line noise when the split is searched after the claims: the
     * 3% medical threshold (s. 118.2(1)), the spouse amount's basic personal amount and OAS recovery, Schedule 2's
     * transferred amount and spouse's age amount (s. 118.8), and the top-up credit's line (s. 118(11)), rounded up. A
     * province's own claims add {@code ProvincialTax.claimLineNoise}.
     */
    WorkingMoney CLAIM_NOISE = WorkingMoney.of(new BigDecimal("0.01"));

    /**
     * How far above the least the chosen split's tax may be, for a couple's line noise (docs/model/personal-tax.md,
     * Pension split stability): a cent walked or pruned by a slope's sign is within twice the noise; a gap closed by its
     * convexity bound, four times more.
     */
    static WorkingMoney margin(WorkingMoney noise) {
        return noise.times(6);
    }

    /**
     * How far above the least the chosen split's tax may be where a piece is searched within a slope bound ({@link
     * Fallback}), the couple's tax not proved convex on it: a flat range of it takes its width over twice this in
     * filings, some 35 on $1,650 here against 600 at {@link #margin} (the owner's, 2026-12-08;
     * docs/model/personal-tax.md, Pension split stability).
     */
    Money FALLBACK_MARGIN = Money.of(25);

    /**
     * A range of whole cents of the split on which the couple's tax is convex up to its noise, or, where a return's s.
     * 20(12) deduction moves with the split and its convexity isn't proved, searched within a slope bound.
     *
     * @param low            its first cent
     * @param high           its last cent
     * @param fallback       where the deduction may move and the tax isn't proved convex: how it is searched; null where
     *     it is
     * @param deductionNoise where a deduction moves on a convex piece, what it adds to the couple's line noise (line
     *     23200 written up to the cent, the credits' rooms it is worked from to the cent); null where none moves
     */
    @Builder(toBuilder = true)
    record Piece(
            Money low,
            Money high,
            @Nullable Fallback fallback,
            @Nullable WorkingMoney deductionNoise) {

        public Piece {
            requireNonNull(low);
            requireNonNull(high);
            if (high.isLessThan(low)) {
                throw new IllegalArgumentException("high " + high + " is below low " + low);
            }
        }

        /** The couple's tax's noise on this piece: the couple's line noise and what a deduction adds. */
        WorkingMoney noise(WorkingMoney couple) {
            return deductionNoise == null ? couple : couple.plus(deductionNoise);
        }
    }

    /**
     * A piece where a s. 20(12) deduction moves with the split.
     *
     * @param steepest the most the couple's tax moves a dollar of split, null where nothing bounds it
     * @param floor    the least the couple's tax can be: what the search's miss is counted from where nothing bounds it
     */
    @Builder(toBuilder = true)
    record Fallback(@Nullable BigDecimal steepest, Money floor) {

        public Fallback {
            requireNonNull(floor);
        }
    }

    /**
     * The couple's tax at a split, and whether the federal tax of each return is the minimum tax (s. 127.5): where that
     * changes between two cents filed, the tax may jump, so the piece is cut there.
     */
    @Builder(toBuilder = true)
    record CoupleTax(Money tax, boolean giverMinimumTax, boolean receiverMinimumTax) {

        public CoupleTax {
            requireNonNull(tax);
        }

        boolean sameRegime(CoupleTax other) {
            return giverMinimumTax == other.giverMinimumTax && receiverMinimumTax == other.receiverMinimumTax;
        }
    }
}
