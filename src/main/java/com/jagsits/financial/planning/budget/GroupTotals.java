package com.jagsits.financial.planning.budget;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.BudgetItemId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder(toBuilder = true)
public record GroupTotals(
        @Planner Map<String, Money> groups, @Planner Money ungrouped) implements Deflatable<GroupTotals> {

    public GroupTotals {
        groups = unmodifiableMap(new LinkedHashMap<>(groups));
        requireNonNull(ungrouped);
    }

    /**
     * None when there are no items, so the response leaves it out.
     */
    public static @Nullable GroupTotals of(
            List<? extends BudgetItem> items, Map<? extends BudgetItemId, Money> amounts) {
        if (items.isEmpty()) {
            return null;
        }
        var groups = new LinkedHashMap<String, Money>();
        Money ungrouped = Money.ZERO;
        for (var item : items) {
            Money amount = amounts.getOrDefault(item.getId(), Money.ZERO);
            if (item.getGroup() != null) {
                groups.merge(item.getGroup(), amount, Money::plus);
            } else {
                ungrouped = ungrouped.plus(amount);
            }
        }
        return GroupTotals.builder().groups(groups).ungrouped(ungrouped).build();
    }

    @Override
    public GroupTotals deflate(Factor inflationFactor) {
        var mapped = new LinkedHashMap<String, Money>();
        groups.forEach((group, amount) -> mapped.put(group, amount.deflate(inflationFactor)));
        return GroupTotals.builder()
                .groups(mapped)
                .ungrouped(ungrouped.deflate(inflationFactor))
                .build();
    }
}
