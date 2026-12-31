package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.event.PlanDate;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * A benefit under the United States' social security legislation, in Canadian dollars, paid from outside the plan with
 * nothing withheld (Canada-U.S. Tax Convention Art. XVIII(5)(a) leaves it to Canada alone to tax): taxed as a CPP
 * benefit with part of it deducted (the person's {@code usSocialSecurityBenefitsSinceBefore1996}).
 */
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
class UsSocialSecurityIncome extends Income {

    @Override
    public Income.Type getType() {
        return Income.Type.US_SOCIAL_SECURITY;
    }

    @Override
    public IncomePayment.Type paymentType() {
        return IncomePayment.Type.US_SOCIAL_SECURITY;
    }

    /** It pays while the person lives. */
    @Override
    PlanDate defaultEnds() {
        return PlanDate.Death.builder().personId(getPersonId()).build();
    }

    /** Indexed each year, as the plan's government benefits are, to the plan's inflation. */
    @Override
    Growth defaultGrowth() {
        return Growth.inflation();
    }
}
