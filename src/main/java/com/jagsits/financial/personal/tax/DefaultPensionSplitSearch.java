package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Convex;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Solved;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The least of the couple's tax over the pieces where it is convex ({@link PensionSplitPieces}), each searched by
 * {@link Convex}, then the tie rule's left edge taken across the pieces from the left: the first piece with a cent filed
 * within a cent of the least gives the answer, the pieces before it proved above that less the margin ({@link
 * PensionSplitSearch#margin}). A convex piece where a s. 20(12) deduction moves is searched on its own noise ({@link
 * PensionSplitSearch.Piece#noise}); one where its convexity isn't proved, within its slope bound ({@link
 * Optimum#lowest}) to the fallback's own margin ({@link PensionSplitSearch#FALLBACK_MARGIN}). The pieces are searched lowest ends first, each under the least filed so far: one proved no lower
 * than that less the margin is left there. Where minimum tax starts or stops applying to a return between two cents
 * filed in a piece, the piece is cut there and each side searched again.
 */
class DefaultPensionSplitSearch implements PensionSplitSearch {

    /** Couple filings a convex piece's search may take: about 30 is usual. */
    static final int CONVEX_LIMIT = 400;

    /** Couple filings a fallback piece's search may take. */
    static final int FALLBACK_LIMIT = 2_000;

    /** The tie rule's window: of the cents filed, the smallest within a cent of the least. */
    private static final Money WINDOW = Money.CENT;

    /**
     * The steepest, a dollar of split, the fallback searches at where nothing bounds the slope, its result never called
     * settled.
     */
    private static final BigDecimal UNBOUNDED_STEEPEST = BigDecimal.TWO;

    @Override
    public Solved<Money> lowest(List<Branch> branches, WorkingMoney noise, @Nullable Money initialCeiling) {
        WorkingMoney margin = PensionSplitSearch.margin(noise);
        // The least of every branch's pieces' ends, each filed by its piece's search anyway, then of what each search
        // finds: a piece (or whole way) that can't hold the least of them all is left once that is shown.
        var open = new ArrayList<Entry>();
        Money ceiling = initialCeiling;
        for (var branch : branches) {
            var filed = new HashMap<Long, CoupleTax>();
            Function<Long, CoupleTax> at =
                    x -> filed.computeIfAbsent(x, c -> branch.coupleTax().apply(toMoney(c)));
            for (var piece : branch.pieces()) {
                for (var end : List.of(piece.low(), piece.high())) {
                    Money tax = at.apply(cents(end)).tax();
                    ceiling = ceiling == null ? tax : ceiling.min(tax);
                }
                open.add(Entry.builder().piece(piece).filed(filed).at(at).build());
            }
        }
        if (ceiling == null) {
            throw new IllegalArgumentException("No pieces to search");
        }
        // The piece whose ends are lowest first, so the pieces after it are searched under a least near the last.
        var searched = new ArrayList<Searched>();
        while (!open.isEmpty()) {
            var entry = Collections.min(
                    open,
                    Comparator.comparing((Entry e) -> e.at().apply(
                                            cents(e.piece().low()))
                                    .tax()
                                    .min(e.at().apply(cents(e.piece().high())).tax()))
                            .thenComparing(e -> e.piece().low()));
            open.remove(entry);
            var result = search(entry, noise, margin, ceiling.toWorking());
            var jump = jump(entry.piece(), entry.filed(), entry.at());
            if (jump.isPresent()) {
                long cut = jump.get();
                open.add(entry.toBuilder()
                        .piece(entry.piece().toBuilder().low(toMoney(cut)).build())
                        .build());
                open.add(entry.toBuilder()
                        .piece(entry.piece().toBuilder().high(toMoney(cut - 1)).build())
                        .build());
                continue;
            }
            searched.add(result);
            ceiling = ceiling.min(result.value());
        }
        searched.sort(Comparator.comparing(s -> s.piece().low()));
        Searched best = null;
        for (var each : searched) {
            if (best == null || each.value().isLessThan(best.value())) {
                best = each;
            }
        }
        if (best == null) {
            throw new IllegalArgumentException("No pieces to search");
        }
        Money level = best.value().plus(WINDOW);
        Convergence convergence = worst(searched);
        Long bestEdge = null;
        for (var each : searched) {
            if (bestEdge != null && cents(each.piece().low()) >= bestEdge) {
                break;
            }
            var edge = each.leftEdge(level, margin);
            if (edge.convergence().missed().isGreaterThan(convergence.missed())) {
                convergence = edge.convergence();
            }
            if (edge.value().isPresent() && (bestEdge == null || edge.value().get() < bestEdge)) {
                bestEdge = edge.value().get();
            }
        }
        return Solved.of(toMoney(bestEdge != null ? bestEdge : best.least()), convergence);
    }

    @Builder(toBuilder = true)
    private record Entry(
            Piece piece,

            @SharedMutable("live cache of couple filings populated lazily by at during the branch search")
            Map<Long, CoupleTax> filed,

            Function<Long, CoupleTax> at) {}

    private static Searched search(Entry entry, WorkingMoney noise, WorkingMoney margin, WorkingMoney ceiling) {
        var piece = entry.piece();
        var at = entry.at();
        var filed = entry.filed();
        long low = cents(piece.low());
        long high = cents(piece.high());
        var fallback = piece.fallback();
        if (fallback == null) {
            var convex = Convex.over(x -> at.apply(x).tax().toWorking(), low, high, piece.noise(noise));
            var least = convex.least(margin, ceiling, CONVEX_LIMIT);
            return Searched.builder()
                    .piece(piece)
                    .filed(filed)
                    .convex(convex)
                    .least(least.value())
                    .value(at.apply(least.value()).tax())
                    .convergence(least.convergence())
                    .build();
        }
        // Not proved convex: searched to the fallback's promise, the couple's own where that is wider.
        WorkingMoney within = margin.max(FALLBACK_MARGIN.toWorking());
        if (fallback.steepest() != null
                && high - low >= Optimum.DEFAULT_GRID_STEPS
                && new GridBound(ceiling.minus(within), fallback.steepest(), noise, low, high, at)
                        .above(0, Optimum.DEFAULT_GRID_STEPS)) {
            long least = at.apply(high).tax().isLessThan(at.apply(low).tax()) ? high : low;
            return Searched.builder()
                    .piece(piece)
                    .filed(filed)
                    .convex(null)
                    .least(least)
                    .value(at.apply(least).tax())
                    .convergence(Convergence.NONE)
                    .build();
        }
        BigDecimal steepest = fallback.steepest() == null ? UNBOUNDED_STEEPEST : fallback.steepest();
        var shape = Optimum.Shape.builder()
                .noise(noise)
                .steepest(steepest)
                .tieOrder(Optimum.TieOrder.SMALLEST_X)
                .margin(within)
                .build();
        // Over money: the slope bound is a dollar of split, scaled there to the cents searched.
        var least = Optimum.lowest(
                m -> at.apply(cents(m)).tax().toWorking(), piece.low(), piece.high(), shape, FALLBACK_LIMIT);
        Money value = at.apply(cents(least.value())).tax();
        var convergence = least.convergence();
        if (fallback.steepest() == null) {
            convergence = convergence.toBuilder()
                    .missed(convergence
                            .missed()
                            .max(value.minus(fallback.floor()))
                            .max(Money.DOLLAR))
                    .build();
        }
        return Searched.builder()
                .piece(piece)
                .filed(filed)
                .convex(null)
                .least(cents(least.value()))
                .value(value)
                .convergence(convergence)
                .build();
    }

    /**
     * Whether every cent of a fallback piece between two points of the grid its search starts on ({@link
     * Optimum#lowest}: {@code from} and {@code to} of {@code steps} intervals over {@code [low, high]}) is proved at
     * least {@code floor} by the slope bound: the tax, within the noise of a function moving at most {@code steepest}
     * a dollar, is at least the mean of the two points' less the bound over half their distance and twice the noise.
     * Where it isn't, each half between them is tried, down to the grid's intervals.
     */
    @RequiredArgsConstructor
    private static final class GridBound {

        private final WorkingMoney floor;
        private final BigDecimal steepest;
        private final WorkingMoney noise;
        private final long low;
        private final long high;
        private final Function<Long, CoupleTax> at;

        private boolean above(int from, int to) {
            long a = gridPoint(low, high, from);
            long b = gridPoint(low, high, to);
            WorkingMoney mean = at.apply(a)
                    .tax()
                    .toWorking()
                    .plus(at.apply(b).tax().toWorking())
                    .dividedBy(2);
            WorkingMoney fall =
                    Money.CENT.toWorking().times(steepest).times(b - a).dividedBy(2);
            if (!mean.minus(fall).minus(noise.times(2)).isLessThan(floor)) {
                return true;
            }
            if (to - from <= 1) {
                return false;
            }
            int middle = from + (to - from) / 2;
            return above(from, middle) && above(middle, to);
        }
    }

    /** The {@code i}th point of the grid of {@link Optimum#DEFAULT_GRID_STEPS} intervals over {@code [low, high]}. */
    private static long gridPoint(long low, long high, int i) {
        return low
                + BigDecimal.valueOf(high - low)
                        .multiply(BigDecimal.valueOf(i))
                        .divide(BigDecimal.valueOf(Optimum.DEFAULT_GRID_STEPS), 0, RoundingMode.HALF_UP)
                        .longValueExact();
    }

    /**
     * The first cent at which minimum tax starts or stops applying to a return between two cents filed in the piece,
     * where it does: halved to the cent.
     */
    private static Optional<Long> jump(Piece piece, Map<Long, CoupleTax> filed, Function<Long, CoupleTax> at) {
        long low = cents(piece.low());
        long high = cents(piece.high());
        var inPiece = filed.keySet().stream()
                .filter(x -> x >= low && x <= high)
                .sorted()
                .toList();
        for (int i = 0; i + 1 < inPiece.size(); i++) {
            long lo = inPiece.get(i);
            long hi = inPiece.get(i + 1);
            var from = at.apply(lo);
            if (from.sameRegime(at.apply(hi))) {
                continue;
            }
            while (hi - lo > 1) {
                long middle = lo + (hi - lo) / 2;
                if (from.sameRegime(at.apply(middle))) {
                    lo = middle;
                } else {
                    hi = middle;
                }
            }
            return Optional.of(hi);
        }
        return Optional.empty();
    }

    private static Convergence worst(List<Searched> searched) {
        Convergence worst = Convergence.NONE;
        for (var each : searched) {
            if (each.convergence().missed().isGreaterThan(worst.missed())) {
                worst = each.convergence();
            }
        }
        return worst;
    }

    private static long cents(Money amount) {
        return amount.ratioTo(Money.CENT).longValueExact();
    }

    private static Money toMoney(long cents) {
        return Money.CENT.times(cents);
    }

    /**
     * A piece searched: its least, and the search to take its tie rule's left edge from (none for a fallback piece,
     * whose cents filed are read).
     */
    @Builder(toBuilder = true)
    private record Searched(
            Piece piece,

            @SharedMutable("live cache of couple filings shared across pieces of the branch")
            Map<Long, CoupleTax> filed,

            @Nullable Convex convex,
            long least,
            Money value,
            Convergence convergence) {

        /** The smallest cent of the piece within the window of the least, if any. */
        Solved<Optional<Long>> leftEdge(Money level, WorkingMoney margin) {
            if (convex != null) {
                var edge = convex.leftEdge(level.toWorking(), margin, CONVEX_LIMIT);
                return Solved.of(edge.value().map(Convex.Edge::within), edge.convergence());
            }
            long low = cents(piece.low());
            long high = cents(piece.high());
            var edge = filed.entrySet().stream()
                    .filter(e -> e.getKey() >= low && e.getKey() <= high)
                    .filter(e -> !e.getValue().tax().isGreaterThan(level))
                    .map(Map.Entry::getKey)
                    .min(Long::compare);
            return Solved.of(edge, Convergence.NONE);
        }
    }
}
