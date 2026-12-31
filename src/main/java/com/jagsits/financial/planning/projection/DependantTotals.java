package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;

/**
 * One dependant's plan-end closing balances and cumulative flows summed across the projection.
 */
@Builder(toBuilder = true)
public record DependantTotals(
        @Planner Money closingCash,
        @Planner Money closingRegistered,
        @Planner Money closingNonRegistered,
        @Planner Money closing,
        @Planner Money deposits,
        @Planner Money withdrawals,
        @Planner Money growth,
        @Planner Money accountIncome,
        @Planner Money dividends,
        @Planner Money trustDistributions,
        @Planner Money income,
        @Planner Money tax) {

    public DependantTotals {
        requireNonNull(closingCash);
        requireNonNull(closingRegistered);
        requireNonNull(closingNonRegistered);
        requireNonNull(closing);
        requireNonNull(deposits);
        requireNonNull(withdrawals);
        requireNonNull(growth);
        requireNonNull(accountIncome);
        requireNonNull(dividends);
        requireNonNull(trustDistributions);
        requireNonNull(income);
        requireNonNull(tax);
    }

    @JsonProperty
    public boolean hasTrustDistributions() {
        return !trustDistributions.isZero();
    }
}
