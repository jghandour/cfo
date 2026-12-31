package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.Builder;

/**
 * {@code LEAST_TAX}'s agreement for an associated group none of whose members gives a percentage (s. 125(3)): the
 * percentages, at Schedule 23 column 5's precision, that make the group's tax least as the law works it on the
 * unrounded limits ({@link #saving}: what they take off before any line is written in whole dollars), ties to the
 * agreement {@code LARGEST_INCOME_FIRST} files ({@link BusinessLimits#largestIncomeFirst}). The lines' whole-dollar
 * rounding can leave another agreement filing up to a few dollars less net tax; the net tax as filed is the check that
 * keeps the choice never worse than {@code LARGEST_INCOME_FIRST}'s (ElectingCorporateTaxCalculator).
 *
 * <p>A member's percentage feeds two limits: line 428, its federal limit after the grinds (s. 125(3)(a), (5)(b),
 * (5.1)), and the province's, as its own Act works one from the same percentage (its strategy's, which may grind it
 * otherwise). Each is the percentage's share of the limit on 100% ({@link
 * BusinessLimits#perShare}), less what the member assigns (s. 125(3.1); the province's own). Its small business income
 * is the least of its business income and each limit (line 400; the province's), and each dollar of it takes off the
 * federal small business deduction's rate less the general rate reduction's (the dollar leaves full-rate taxable
 * income, s. 123.4) and the province's worth ({@link ProvincialCorporateTax#smallBusinessWorth}). So what a member's
 * percentage saves is a sum of the two capped lines: rising at the two rates' worth until the larger limit covers its
 * income, then at the smaller limit's alone until that one does, then not at all. Members don't touch each other's
 * limits, so the group's saving is the members' added.
 *
 * <p>Each member's saving, step by step of column 5 (a hundredth of a percent), falls in blocks of equal gain, and a
 * concave sum of separate parts under one budget is greatest taken greedily: the steps of greatest gain first, ties to
 * the largest business income, then the request's order, until what the agreement leaves the members ({@link
 * BusinessLimits#left}) runs out. The member it runs out on takes the rest of it (below a step), and where it runs out
 * on none, the largest business income takes the rest. A member assigning part of its limit (line 515) gains nothing
 * until its limit passes what it assigns: those steps are pooled with the first that gain, at their average, which is
 * least where the pool is taken whole.
 *
 * <p>The tie: the construction is filed only where it saves strictly more than {@code LARGEST_INCOME_FIRST}'s agreement,
 * each worked by the same figure; else that agreement is, percentage for percentage. Where several agreements reach the
 * most (the limit left to members gaining alike, or to none gaining), the construction's differs from the old rule's
 * while saving nothing more, and filing it would only move tax from one member to another (at a death, from one estate
 * to another). The electing calculator then keeps it only where the request's net tax as filed is strictly less too
 * ({@link ElectingCorporateTaxCalculator}).
 */
final class LeastTaxAgreement {

    /** Column 5's steps in 100%: a hundredth of a percent. */
    private static final long STEPS = 10_000;

    private static final MathContext PRECISION = MathContext.DECIMAL128;

    private LeastTaxAgreement() {}

    /**
     * @param rank    its place by business income, largest first, then the request's order
     * @param steps   the column 5 steps in it
     * @param gain    the tax each step takes off, before any line is written
     * @param ordinal its place among the member's blocks
     */
    @Builder(toBuilder = true)
    private record Block(int rank, long steps, BigDecimal gain, int ordinal) {}

    @Statute(act = Act.INCOME_TAX_ACT, section = "125(3)", name = "Associated corporations' business limit")
    static Map<CorporationId, Rate> of(
            Year year,
            CorporateTaxTables tables,
            AssociatedMembers group,
            ByProvince<ProvincialCorporateTax> provinces) {
        var shares = new LinkedHashMap<CorporationId, Rate>();
        var leftToMembers = BusinessLimits.left(group);
        if (leftToMembers.isEmpty()) {
            group.members().forEach(c -> shares.put(c.getId(), Rate.ZERO));
            return shares;
        }
        Rate left = leftToMembers.get();
        long budget = left.value()
                .multiply(BigDecimal.valueOf(STEPS))
                .setScale(0, RoundingMode.DOWN)
                .longValueExact();
        var savings = savings(year, tables, group, provinces);
        var floors = BusinessLimits.floors(tables, group);
        var byIncome = new ArrayList<CorporateTaxYear>(group.members());
        // Stable: equal incomes keep the request's order.
        byIncome.sort(Comparator.comparing(
                        (CorporateTaxYear c) -> getRequired(savings, c.getId()).income())
                .reversed());
        // A member assigning part of its limit has at least what its assignments need (s. 125(3.2)); the search is
        // above it.
        long[] taken = new long[byIncome.size()];
        long remaining = budget;
        var blocks = new ArrayList<Block>();
        for (int rank = 0; rank < byIncome.size(); rank++) {
            var id = byIncome.get(rank).getId();
            taken[rank] = steps(floors.getOrDefault(id, Rate.ZERO));
            remaining = Math.max(0, remaining - taken[rank]);
            blocks.addAll(getRequired(savings, id).blocks(rank, taken[rank], budget));
        }
        blocks.sort(Comparator.comparing(Block::gain)
                .reversed()
                .thenComparingInt(Block::rank)
                .thenComparingInt(Block::ordinal));
        int rest = 0;
        for (var block : blocks) {
            if (remaining == 0 || block.gain().signum() <= 0) {
                break;
            }
            long take = Math.min(block.steps(), remaining);
            taken[block.rank()] += take;
            remaining -= take;
            if (remaining == 0) {
                rest = block.rank();
            }
        }
        Rate total = Rate.ZERO;
        for (int rank = 0; rank < byIncome.size(); rank++) {
            Rate share = Rate.of(BigDecimal.valueOf(taken[rank], 4));
            shares.put(byIncome.get(rank).getId(), share);
            total = total.plus(share);
        }
        shares.merge(byIncome.get(rest).getId(), left.minus(total), Rate::plus);
        // The tie: LARGEST_INCOME_FIRST's agreement unless the construction saves strictly more. Each figure is exact
        // on the unrounded limits (a share of the limit on 100% capped at a cent income, times a worth), so where both
        // save the same, as where the limit goes to members gaining alike or to none gaining, the old rule's is filed
        // percentage for percentage: an agreement saving nothing more would only move tax between the members. A
        // preference by less than the lines' whole-dollar rounding must still pass the electing calculator's check on
        // the net tax as filed.
        var stated = BusinessLimits.largestIncomeFirst(year, tables, group);
        var chosen = saved(savings, shares).compareTo(saved(savings, stated)) > 0 ? shares : stated;
        // The request's order, as the agreement is filed.
        var ordered = new LinkedHashMap<CorporationId, Rate>();
        group.members().forEach(c -> ordered.put(c.getId(), chosen.getOrDefault(c.getId(), Rate.ZERO)));
        return ordered;
    }

    /**
     * The figure {@code LEAST_TAX} makes greatest, for any agreement of the group's members: the tax its percentages
     * take off as the law works it on the unrounded limits (each member's least of its business income and each limit,
     * times that limit's worth), before any line is written in whole dollars. No agreement at column 5's precision
     * has a greater one than {@link #of}'s (the construction, or {@code LARGEST_INCOME_FIRST}'s where that has as
     * great a one).
     */
    static BigDecimal saving(
            Year year,
            CorporateTaxTables tables,
            AssociatedMembers group,
            ByProvince<ProvincialCorporateTax> provinces,
            Map<CorporationId, Rate> shares) {
        return saved(savings(year, tables, group, provinces), shares);
    }

    /** Each member's saving by its percentage, in the request's order. */
    @ReadsTheAmount(
            "the allocation's steps: each member's income and limits as plain decimals, to rank what a step saves")
    private static Map<CorporationId, Saving> savings(
            Year year,
            CorporateTaxTables tables,
            AssociatedMembers group,
            ByProvince<ProvincialCorporateTax> provinces) {
        var rates = tables.federal().getPartI();
        BigDecimal federalWorth = rates.getSmallBusinessDeductionRate()
                .value()
                .subtract(rates.getGeneralReductionRate().value());
        var savings = new LinkedHashMap<CorporationId, Saving>();
        for (var c : group.members()) {
            var province = provinces.get(c.getProvince());
            savings.put(
                    c.getId(),
                    Saving.builder()
                            .income(BusinessLimits.activeBusinessIncome(year, c, tables.federal())
                                    .atLeastZero()
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                    .amount())
                            .perShare(BusinessLimits.perShare(year, tables, c, group, province))
                            .assigned(c.businessLimitAssigned().amount())
                            .federalWorth(federalWorth)
                            .provincialWorth(province.smallBusinessWorth(year, c.taxYear(year))
                                    .value())
                            .build());
        }
        return savings;
    }

    /** A percentage in column 5's steps. */
    private static long steps(Rate share) {
        return share.value()
                .multiply(BigDecimal.valueOf(STEPS))
                .setScale(0, RoundingMode.CEILING)
                .longValueExact();
    }

    /** What an agreement's percentages save the group: the members' savings added. */
    private static BigDecimal saved(Map<CorporationId, Saving> savings, Map<CorporationId, Rate> shares) {
        var saved = BigDecimal.ZERO;
        for (var saving : savings.entrySet()) {
            saved = saved.add(saving.getValue()
                    .at(shares.getOrDefault(saving.getKey(), Rate.ZERO).value()));
        }
        return saved;
    }

    /**
     * What a member's percentage saves: {@code federalWorth} on the least of its income and line 428, {@code
     * provincialWorth} on the least of it and the province's limit, each limit the percentage's share of the one on
     * 100% less what it assigns (the federal limit's assignment ground with it, s. 125(3.1), (5.1)'s A).
     */
    @Builder(toBuilder = true)
    private record Saving(
            BigDecimal income,
            BusinessLimits.PerShare perShare,
            BigDecimal assigned,
            BigDecimal federalWorth,
            BigDecimal provincialWorth) {

        @ReadsTheAmount("the allocation's steps: a limit as a plain decimal, to rank what a step saves")
        private BigDecimal federal() {
            return perShare.federal().amount();
        }

        @ReadsTheAmount("the allocation's steps: a limit as a plain decimal, to rank what a step saves")
        private BigDecimal provincial() {
            return perShare.provincial().amount();
        }

        /**
         * What line 428 loses to the assignment: the assigned part of the limit before the days (s. 125(3.1), (5)(b)),
         * by them and ground as the rest is.
         */
        @ReadsTheAmount("the allocation's steps: a limit as a plain decimal, to rank what a step saves")
        private BigDecimal federalAssigned() {
            var limit = perShare.limit().amount();
            return limit.signum() <= 0
                    ? BigDecimal.ZERO
                    : assigned.multiply(federal()).divide(limit, PRECISION);
        }

        /** The saving at {@code step} steps of column 5. */
        private BigDecimal at(long step) {
            return at(BigDecimal.valueOf(step).divide(BigDecimal.valueOf(STEPS), PRECISION));
        }

        /**
         * The saving at {@code share} of the limit, exact but for what the assignment's grind divides: a later taxation
         * year ending in the calendar year has no more than its first one's percentage of either limit, each year's
         * assignment coming off the lesser (s. 125(3.1), (5)(a) and the province's tax Act), so a share past it
         * saves what it does there.
         */
        private BigDecimal at(BigDecimal share) {
            var most = perShare.most();
            var counted = most == null ? share : share.min(most.value());
            var federal = federal().multiply(counted).subtract(federalAssigned());
            return federalWorth
                    .multiply(capped(federal))
                    .add(provincialWorth.multiply(
                            capped(provincial().multiply(counted).subtract(assigned))));
        }

        private BigDecimal capped(BigDecimal limit) {
            return limit.max(BigDecimal.ZERO).min(income);
        }

        /**
         * The steps where the saving bends: where each limit passes what's assigned, where it covers the income and
         * where a later year's percentage reaches its first year's, each as the steps either side of it, from the
         * floor its assignments need ({@code from}) up to the budget.
         */
        private List<Block> blocks(int rank, long from, long budget) {
            var blocks = new ArrayList<Block>();
            if (income.signum() <= 0 || from >= budget) {
                return blocks;
            }
            var markers = new TreeSet<Long>();
            markers.add(from);
            markers.add(budget);
            mark(markers, federal(), federalAssigned(), budget);
            mark(markers, provincial(), assigned, budget);
            var most = perShare.most();
            if (most != null) {
                markSteps(markers, most.value().multiply(BigDecimal.valueOf(STEPS)), budget);
            }
            var pooled = new ArrayDeque<Block>();
            Long last = null;
            for (long to : markers.tailSet(from)) {
                if (last != null && to > last) {
                    long steps = to - last;
                    var block = Block.builder()
                            .rank(rank)
                            .steps(steps)
                            .gain(at(to).subtract(at(last)).divide(BigDecimal.valueOf(steps), PRECISION))
                            .ordinal(0)
                            .build();
                    // A later block gaining at least as much as the one before it is pooled with it (the steps of
                    // an assignment, gaining nothing, before those that gain).
                    while (!pooled.isEmpty()
                            && block.gain().compareTo(pooled.peekLast().gain()) >= 0) {
                        var before = pooled.removeLast();
                        long all = before.steps() + block.steps();
                        block = block.toBuilder()
                                .steps(all)
                                .gain(before.gain()
                                        .multiply(BigDecimal.valueOf(before.steps()))
                                        .add(block.gain().multiply(BigDecimal.valueOf(block.steps())))
                                        .divide(BigDecimal.valueOf(all), PRECISION))
                                .build();
                    }
                    pooled.addLast(block);
                }
                last = to;
            }
            int ordinal = 0;
            for (var block : pooled) {
                blocks.add(block.toBuilder().ordinal(ordinal++).build());
            }
            return blocks;
        }

        /** The steps either side of where {@code limit} on 100% passes {@code offset} and where it covers the income. */
        private void mark(TreeSet<Long> markers, BigDecimal limit, BigDecimal offset, long budget) {
            if (limit.signum() <= 0) {
                return;
            }
            for (var at : List.of(offset, offset.add(income))) {
                markSteps(markers, at.multiply(BigDecimal.valueOf(STEPS)).divide(limit, PRECISION), budget);
            }
        }

        /** The steps either side of {@code step}, within the budget. */
        private static void markSteps(TreeSet<Long> markers, BigDecimal step, long budget) {
            for (var rounding : List.of(RoundingMode.FLOOR, RoundingMode.CEILING)) {
                var marker = step.setScale(0, rounding);
                if (marker.compareTo(BigDecimal.valueOf(budget)) < 0) {
                    markers.add(marker.longValueExact());
                }
            }
        }
    }
}
