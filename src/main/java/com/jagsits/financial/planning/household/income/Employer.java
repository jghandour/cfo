package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** A plan corporation (its salaries share its maximums), else the salary's own employer outside the plan. */
@Builder(toBuilder = true)
record Employer(
        @Nullable CorporationId corporationId, @Nullable IncomeId incomeId) {}
