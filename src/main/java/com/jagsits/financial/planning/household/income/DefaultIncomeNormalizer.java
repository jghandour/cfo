package com.jagsits.financial.planning.household.income;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.event.PlanDate;
import java.time.Year;
import java.util.Map;

class DefaultIncomeNormalizer implements IncomeNormalizer {

    @Override
    public Income normalize(
            Income income,
            Year startYear,
            AccountId cashFlowAccountId,
            Map<CorporationId, Province> payerProvinces,
            boolean dependant) {
        var builder = income.toBuilder()
                .starts(income.findStarts().orElse(PlanDate.of(startYear.atDay(1))))
                .toAccountId(income.findToAccountId().orElse(cashFlowAccountId))
                .amount(income.getAmount().normalized(income.defaultGrowth()));
        // A SINGLE payment's stays empty, as validation requires (Income.getEnds answers for it).
        if (income.getFrequency().isRecurring()) {
            builder.ends(income.findEnds()
                    .orElseGet(() -> dependant ? PlanDate.LastDeath.builder().build() : income.defaultEnds()));
        }
        var normalized = builder.build();
        return income.findPayerId()
                .map(payer -> normalized.withPayerProvince(getRequired(payerProvinces, payer)))
                .orElse(normalized);
    }
}
