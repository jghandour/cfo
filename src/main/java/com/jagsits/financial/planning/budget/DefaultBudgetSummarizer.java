package com.jagsits.financial.planning.budget;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;
import static org.apache.commons.collections4.CollectionUtils.emptyIfNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.BudgetItemId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

class DefaultBudgetSummarizer implements BudgetSummarizer {

    @Override
    public BudgetSummary summarize(BudgetSummaryRequest request) {
        return BudgetSummary.builder()
                .expenses(section(request.getExpenses()))
                .transfers(section(request.getTransfers()))
                .build();
    }

    // The summary reads rows as the page has them, unvalidated: list elements, ids, frequencies or amounts can be null.
    @SuppressWarnings("ConstantValue")
    private static BudgetSummary.Section section(List<? extends BudgetItem> items) {
        var present = emptyIfNull(items).stream()
                .filter(Objects::nonNull)
                .filter(item -> item.getId() != null)
                .toList();
        var lines = present.stream().map(DefaultBudgetSummarizer::line).toList();
        return BudgetSummary.Section.builder()
                .lines(lines)
                .annualTotal(sum(lines, false))
                .oneTimeTotal(sum(lines, true))
                .annualByGroup(GroupTotals.of(itemsOf(present, lines, false), amounts(lines, false)))
                .oneTimeByGroup(GroupTotals.of(itemsOf(present, lines, true), amounts(lines, true)))
                .build();
    }

    // The summary reads rows as the page has them, unvalidated: a frequency or an amount can be missing.
    @SuppressWarnings("ConstantValue")
    private static BudgetSummary.Line line(BudgetItem item) {
        var frequency = item.getFrequency();
        return BudgetSummary.Line.builder()
                .id(item.getId())
                .paymentsPerYear(frequency == null ? null : frequency.getPaymentsPerYear())
                .oneTime(frequency != null && !frequency.isRecurring())
                .annualAmount(
                        frequency == null
                                ? null
                                : item.findFixedAmount()
                                        .map(amount -> amount.times(frequency.getPaymentsPerYear()))
                                        .orElse(null))
                .build();
    }

    private static Money sum(List<BudgetSummary.Line> lines, boolean oneTime) {
        return lines.stream()
                .filter(l -> l.oneTime() == oneTime)
                .map(BudgetSummary.Line::annualAmount)
                .filter(Objects::nonNull)
                .collect(Money.summing());
    }

    private static List<BudgetItem> itemsOf(
            List<? extends BudgetItem> items, List<BudgetSummary.Line> lines, boolean oneTime) {
        return IntStream.range(0, items.size())
                .filter(i -> lines.get(i).oneTime() == oneTime)
                .<BudgetItem>mapToObj(items::get)
                .toList();
    }

    /** An id given twice (a row being edited) counts once. */
    @SuppressWarnings("ConstantValue")
    private static Map<BudgetItemId, Money> amounts(List<BudgetSummary.Line> lines, boolean oneTime) {
        return lines.stream()
                .filter(l -> l.oneTime() == oneTime && l.id() != null && l.annualAmount() != null)
                .collect(toMap(
                        BudgetSummary.Line::id, l -> requireNonNull(l.annualAmount()), (first, ignored) -> first));
    }
}
