package com.jagsits.financial.personal.tosi;

import static java.util.Collections.unmodifiableList;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.personal.tosi.TosiResponse.Exclusion;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The returns set against what's left of the dividends as split income, for the most excluded: the law sets each
 * return's amount ("to the extent"), not the amounts it goes to. Each dividend in turn, in the order given, takes the
 * most the returns can exclude of it while those before it keep theirs (a return already set on one moved to another
 * it reaches where that frees it), so the total is the most the returns can exclude whatever the order, and each
 * dividend's part follows from the order alone. A dividend's exclusion is the first, in {@link Exclusion}'s order, of
 * the returns that some setting giving every dividend its part puts on it.
 */
final class ReturnsAllocation {

    private ReturnsAllocation() {}

    /**
     * A return: its amount, and the dividends (by index) it reaches, each with the exclusion it's reported under there
     * (a spouse's of 64 dying in the year: (1.1)(c)(i)'s while the union holds, (c)(ii)'s after).
     */
    @Builder
    record Source(WorkingMoney amount, Map<Integer, Exclusion> reaches) {

        Source {
            reaches = Maps.copyOf(reaches);
        }
    }

    /** What the returns exclude of each dividend, and the first exclusion of those set on it (null: none). */
    @Builder
    record Allocated(List<WorkingMoney> excluded, List<@Nullable Exclusion> exclusions) {

        Allocated {
            excluded = List.copyOf(excluded);
            exclusions = unmodifiableList(new ArrayList<>(exclusions));
        }
    }

    static Allocated allocate(List<Source> sources, List<WorkingMoney> split, List<Integer> order) {
        var flow = new Flow(sources, split);
        for (int dividend : order) {
            while (flow.augment(dividend)) {
                // Each path moves at least one return's last part or fills the dividend: a shortest path each time
                // (Edmonds-Karp), so the paths end.
            }
        }
        var exclusions = new ArrayList<@Nullable Exclusion>();
        for (int i = 0; i < split.size(); i++) {
            exclusions.add(flow.taken[i].isPositive() ? flow.firstExclusion(i) : null);
        }
        return Allocated.builder()
                .excluded(List.of(flow.taken))
                .exclusions(exclusions)
                .build();
    }

    /** The returns' amounts set on the dividends: from the year's returns to the dividends they reach. */
    private static final class Flow {
        private final List<Source> sources;
        private final List<WorkingMoney> split;
        private final WorkingMoney[] used;
        private final WorkingMoney[][] set;
        private final WorkingMoney[] taken;

        Flow(List<Source> sources, List<WorkingMoney> split) {
            this.sources = sources;
            this.split = split;
            used = new WorkingMoney[sources.size()];
            Arrays.fill(used, WorkingMoney.ZERO);
            set = new WorkingMoney[sources.size()][split.size()];
            for (var row : set) {
                Arrays.fill(row, WorkingMoney.ZERO);
            }
            taken = new WorkingMoney[split.size()];
            Arrays.fill(taken, WorkingMoney.ZERO);
        }

        /**
         * One more part of the dividend excluded, by the shortest path from a return with some left: a return to a
         * dividend it reaches, from that dividend back to a return set on it, and so on to this dividend. False: none.
         */
        boolean augment(int dividend) {
            if (!split.get(dividend).minus(taken[dividend]).isPositive()) {
                return false;
            }
            int[] fromSource = new int[split.size()];
            Arrays.fill(fromSource, -1);
            int[] fromDividend = new int[sources.size()];
            Arrays.fill(fromDividend, -1);
            boolean[] start = new boolean[sources.size()];
            var queue = new ArrayDeque<Integer>();
            for (int j = 0; j < sources.size(); j++) {
                if (spare(j).isPositive()) {
                    start[j] = true;
                    queue.add(j);
                }
            }
            while (!queue.isEmpty()) {
                int j = queue.poll();
                for (int d : sources.get(j).reaches().keySet()) {
                    if (fromSource[d] >= 0) {
                        continue;
                    }
                    fromSource[d] = j;
                    if (d == dividend) {
                        apply(dividend, fromSource, fromDividend);
                        return true;
                    }
                    for (int back = 0; back < sources.size(); back++) {
                        if (!start[back] && fromDividend[back] < 0 && set[back][d].isPositive()) {
                            fromDividend[back] = d;
                            queue.add(back);
                        }
                    }
                }
            }
            return false;
        }

        private void apply(int dividend, int[] fromSource, int[] fromDividend) {
            WorkingMoney part = split.get(dividend).minus(taken[dividend]);
            int d = dividend;
            int j = fromSource[d];
            while (fromDividend[j] >= 0) {
                part = part.min(set[j][fromDividend[j]]);
                j = fromSource[fromDividend[j]];
            }
            part = part.min(spare(j));
            taken[dividend] = taken[dividend].plus(part);
            while (true) {
                j = fromSource[d];
                set[j][d] = set[j][d].plus(part);
                int before = fromDividend[j];
                if (before < 0) {
                    used[j] = used[j].plus(part);
                    return;
                }
                set[j][before] = set[j][before].minus(part);
                d = before;
            }
        }

        private WorkingMoney spare(int source) {
            return sources.get(source).amount().minus(used[source]);
        }

        /**
         * The first exclusion of the returns that some setting of the same parts puts on the dividend: one set on it, or
         * one reaching it that a cycle of the settings could move onto it (from the dividend back along returns set on
         * it, through the dividends they reach, to the return, or to any return with some left and from it).
         */
        @Nullable
        Exclusion firstExclusion(int dividend) {
            boolean[] sourceReached = new boolean[sources.size()];
            boolean[] dividendReached = new boolean[split.size()];
            boolean spareReached = false;
            var sourcesToVisit = new ArrayDeque<Integer>();
            var dividendsToVisit = new ArrayDeque<Integer>();
            dividendReached[dividend] = true;
            dividendsToVisit.add(dividend);
            while (!dividendsToVisit.isEmpty() || !sourcesToVisit.isEmpty()) {
                while (!dividendsToVisit.isEmpty()) {
                    int d = dividendsToVisit.poll();
                    for (int j = 0; j < sources.size(); j++) {
                        if (!sourceReached[j] && set[j][d].isPositive()) {
                            sourceReached[j] = true;
                            sourcesToVisit.add(j);
                        }
                    }
                }
                while (!sourcesToVisit.isEmpty()) {
                    int j = sourcesToVisit.poll();
                    if (!spareReached && used[j].isPositive()) {
                        // Back to the year's returns, and on to any with some left.
                        spareReached = true;
                        for (int other = 0; other < sources.size(); other++) {
                            if (!sourceReached[other] && spare(other).isPositive()) {
                                sourceReached[other] = true;
                                sourcesToVisit.add(other);
                            }
                        }
                    }
                    for (int next : sources.get(j).reaches().keySet()) {
                        if (!dividendReached[next]) {
                            dividendReached[next] = true;
                            dividendsToVisit.add(next);
                        }
                    }
                }
            }
            Exclusion first = null;
            for (int j = 0; j < sources.size(); j++) {
                var exclusion = sources.get(j).reaches().get(dividend);
                if (exclusion != null
                        && (set[j][dividend].isPositive() || sourceReached[j])
                        && (first == null || exclusion.compareTo(first) < 0)) {
                    first = exclusion;
                }
            }
            return first;
        }
    }
}
