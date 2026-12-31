package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;

/**
 * One corporation's closing balances, cumulative tax and dividends paid, and closing notional tax accounts rolled up
 * across the plan.
 */
@Builder(toBuilder = true)
public record CorporateTotals(
        @Planner Money closingNetAssets,
        @Planner Money closingCash,
        @Planner Money totalTax,
        @Planner Money totalDividendsPaid,
        @Planner Money closingCda,
        @Planner Money closingGrip,
        @Planner Money closingRdtoh,
        @Planner Money closingNotionalTotal) {

    public CorporateTotals {
        requireNonNull(closingNetAssets);
        requireNonNull(closingCash);
        requireNonNull(totalTax);
        requireNonNull(totalDividendsPaid);
        requireNonNull(closingCda);
        requireNonNull(closingGrip);
        requireNonNull(closingRdtoh);
        requireNonNull(closingNotionalTotal);
    }
}
