package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A year's return as assessed, as the benefits on a base year's income read it: its net income (T1 line 23600), its
 * adjusted income (the same with split income in it, YearEndTax.adjustedIncomes) and its Canada workers benefit (line
 * 45300, the next year's advances' base) with the disability supplement in it (Schedule 6 line 40), and the return as the GIS reads it (OAS Act s. 2 "income": "computed in
 * accordance with the Income Tax Act", so as assessed).
 *
 * @param gisIncome none where the projection kept none for the year (a return a rework reassessed before it worked one
 *     out)
 */
@Builder(toBuilder = true)
public record AssessedIncome(
        Money netIncome,
        Money adjustedIncome,
        Money workersBenefit,
        Money workersBenefitDisabilitySupplement,
        GisRequest.@Nullable BaseYearReturn gisIncome) {

    public AssessedIncome {
        requireNonNull(netIncome);
        requireNonNull(adjustedIncome);
        requireNonNull(workersBenefit);
        requireNonNull(workersBenefitDisabilitySupplement);
    }

    /** The benefit's basic amount (ITA s. 122.7(2)): line 45300 without the disability supplement. */
    Money workersBenefitBasic() {
        return workersBenefit.minus(workersBenefitDisabilitySupplement);
    }
}
