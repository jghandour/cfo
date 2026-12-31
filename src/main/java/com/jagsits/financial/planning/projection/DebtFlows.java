package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.debt.CorporateDebtPayment;
import com.jagsits.financial.planning.debt.DebtPayment;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/** Scheduled payments on household and corporate debts (lines of credit, PLOCs, HELOCs, loans). */
@Builder(toBuilder = true)
record DebtFlows(
        List<DebtPayment> payments,
        List<CorporateDebtPayment> corporatePayments,
        Map<CorporationId, Corporation> corporations)
        implements FlowContributor {

    DebtFlows {
        payments = List.copyOf(payments);
        corporatePayments = corporatePayments == null ? List.of() : List.copyOf(corporatePayments);
        corporations = corporations == null ? Map.of() : Map.copyOf(corporations);
    }

    @Override
    public void addTo(PlanFlows flows) {
        payments.forEach(p -> flows.add(HouseholdFlow.DebtPayment.builder()
                .date(p.date())
                .amount(p.amount())
                .interestPaid(p.interestPaid())
                .principalPaid(p.principalPaid())
                .fromAccountId(p.fromAccountId())
                .debtId(p.debtId())
                .ownerId(p.ownerId())
                .coOwnerId(p.coOwnerId())
                .interestDeductible(p.interestDeductible())
                .build()));
        corporatePayments.forEach(p -> {
            TaxCharacter character;
            if (!p.interestDeductible()) {
                character = TaxCharacter.NON_TAXABLE;
            } else {
                DeductibleFrom from = p.deductibleFrom() != null
                        ? p.deductibleFrom()
                        : getRequired(corporations, p.corporationId()).expensesDeductibleFrom(p.date());
                character = from == DeductibleFrom.BUSINESS_INCOME
                        ? TaxCharacter.DEDUCTIBLE_EXPENSE
                        : TaxCharacter.INVESTMENT_EXPENSE;
            }
            flows.add(CorporateFlow.DebtPayment.builder()
                    .date(p.date())
                    .amount(p.amount())
                    .interestPaid(p.interestPaid())
                    .principalPaid(p.principalPaid())
                    .corporationId(p.corporationId())
                    .debtId(p.debtId())
                    .character(character)
                    .build());
        });
    }
}
