package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.planning.event.PlanDate;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
class OtherIncome extends Income {

    @Override
    public Income.Type getType() {
        return Income.Type.OTHER;
    }

    @Override
    public IncomePayment.Type paymentType() {
        return IncomePayment.Type.OTHER;
    }

    @Override
    PlanDate defaultEnds() {
        return PlanDate.Retirement.builder().personId(getPersonId()).build();
    }
}
