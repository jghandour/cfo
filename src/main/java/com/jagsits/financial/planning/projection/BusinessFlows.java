package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.business.BusinessYears;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.util.function.Function;
import lombok.Builder;

/**
 * Each sole proprietorship's monthly business income deposits (into {@code toAccountId}, no withholding) and running
 * cost payments (at month end when accrued, or on their payment dates when scheduled, from the owner's funding chain).
 */
@Builder
record BusinessFlows(BusinessYears businessYears, Function<BusinessId, AccountId> billFrom) implements FlowContributor {

    BusinessFlows {
        requireNonNull(businessYears);
        requireNonNull(billFrom);
    }

    @Override
    public void addTo(PlanFlows flows) {
        for (var accrual : businessYears.accruals()) {
            if (accrual.income().isPositive()) {
                flows.add(HouseholdFlow.Income.builder()
                        .date(accrual.date())
                        .amount(accrual.income())
                        .toAccountId(accrual.toAccountId())
                        .personId(accrual.ownerId())
                        .gross(accrual.income())
                        .withheld(Money.ZERO)
                        .deductions(TaxableAmounts.NONE)
                        .origin(FlowOrigin.SCHEDULED)
                        .character(TaxCharacter.BUSINESS_INCOME)
                        .build());
            }
            if (accrual.hstKept().isPositive()) {
                flows.add(HouseholdFlow.Income.builder()
                        .date(accrual.date())
                        .amount(accrual.hstKept())
                        .toAccountId(accrual.toAccountId())
                        .personId(accrual.ownerId())
                        .gross(accrual.hstKept())
                        .withheld(Money.ZERO)
                        .deductions(TaxableAmounts.NONE)
                        .origin(FlowOrigin.SCHEDULED)
                        .character(TaxCharacter.BUSINESS_INCOME)
                        .build());
            } else if (accrual.hstKept().isNegative()) {
                flows.add(HouseholdFlow.BusinessExpense.builder()
                        .date(accrual.date())
                        .amount(accrual.hstKept().negate())
                        .fromAccountId(billFrom.apply(accrual.businessId()))
                        .businessId(accrual.businessId())
                        .ownerId(accrual.ownerId())
                        .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                        .build());
            }
            for (var cost : accrual.costs()) {
                if (cost.amount().isPositive()) {
                    flows.add(HouseholdFlow.BusinessExpense.builder()
                            .date(accrual.date())
                            .amount(cost.amount())
                            .fromAccountId(billFrom.apply(accrual.businessId()))
                            .businessId(accrual.businessId())
                            .ownerId(accrual.ownerId())
                            .character(cost.character())
                            .build());
                }
            }
        }
        for (var cost : businessYears.costPayments()) {
            flows.add(HouseholdFlow.BusinessExpense.builder()
                    .date(cost.date())
                    .amount(cost.amount())
                    .fromAccountId(billFrom.apply(cost.businessId()))
                    .businessId(cost.businessId())
                    .ownerId(cost.ownerId())
                    .character(cost.character())
                    .build());
        }
    }
}
