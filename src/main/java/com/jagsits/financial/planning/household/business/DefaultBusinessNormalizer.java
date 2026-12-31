package com.jagsits.financial.planning.household.business;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.event.PlanDate;
import java.time.LocalDate;
import java.time.Year;

class DefaultBusinessNormalizer implements BusinessNormalizer {

    @Override
    public Business normalize(Business business, LocalDate startDate, AccountId cashFlowAccountId) {
        var income = business.getBusinessIncome();
        var runningFrom =
                income.findStarts().orElse(PlanDate.of(Year.from(startDate).atDay(1)));
        return business.withBusinessIncome(income.withAmount(income.getAmount().normalized(Growth.none())))
                .withRunningCosts(business.getRunningCosts().stream()
                        .map(cost -> cost.withStarts(cost.findStarts().orElse(runningFrom))
                                .withAmount(cost.getAmount().normalized(Growth.inflation()))
                                .withDeductibleFrom(cost.findDeductibleFrom().orElse(DeductibleFrom.BUSINESS_INCOME)))
                        .toList())
                .withToAccountId(business.findToAccountId().orElse(cashFlowAccountId));
    }
}
