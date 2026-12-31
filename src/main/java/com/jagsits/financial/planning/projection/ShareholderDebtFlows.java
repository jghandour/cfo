package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.shareholder.ShareholderDebts;
import java.util.List;
import lombok.Builder;

/**
 * What people owe the corporations: each advance during the plan leaves the corporation's cash for the borrower's
 * account; each repayment leaves the borrower's account for the corporation's cash, as two
 * flows when it repays both advances that were income (deducted) and others; each year's interest benefit, and what of
 * an advance lent in the plan's years is still owed at its window's close (s. 15(2)), is the borrower's income; the
 * interest they pay leaves their account for the corporation's cash, its interest income.
 */
@Builder(toBuilder = true)
record ShareholderDebtFlows(
        List<ShareholderDebts.Lent> advances,
        List<ShareholderDebts.Repaid> repayments,
        List<ShareholderDebts.Benefit> benefits,
        List<ShareholderDebts.Included> included,
        List<ShareholderDebts.InterestPaid> interestPaid)
        implements FlowContributor {

    ShareholderDebtFlows {
        advances = List.copyOf(advances);
        repayments = List.copyOf(repayments);
        benefits = List.copyOf(benefits);
        included = List.copyOf(included);
        interestPaid = List.copyOf(interestPaid);
    }

    static ShareholderDebtFlows of(ShareholderDebts debts) {
        return builder()
                .advances(debts.advances())
                .repayments(debts.repayments())
                .benefits(debts.benefits())
                .included(debts.included())
                .interestPaid(debts.interestPaid())
                .build();
    }

    @Override
    public void addTo(PlanFlows flows) {
        for (var a : advances) {
            flows.add(CorporateFlow.LentToShareholder.builder()
                    .date(a.date())
                    .amount(a.amount())
                    .corporationId(a.corporationId())
                    .debtAccountId(a.accountId())
                    .build());
            flows.add(HouseholdFlow.Deposit.builder()
                    .date(a.date())
                    .amount(a.amount())
                    .toAccountId(a.to())
                    .reason(HouseholdFlow.Reason.BORROWED_FROM_CORPORATION)
                    .origin(FlowOrigin.SCHEDULED)
                    .character(TaxCharacter.NON_TAXABLE)
                    .payerId(a.corporationId())
                    .build());
        }
        for (var r : repayments) {
            flows.add(CorporateFlow.ShareholderRepaid.builder()
                    .date(r.date())
                    .amount(r.amount())
                    .corporationId(r.corporationId())
                    .debtAccountId(r.accountId())
                    .build());
            repaid(flows, r, r.deductible(), true);
            repaid(flows, r, r.other(), false);
        }
        // The borrower's interest is paid as a repayment is, nothing deducted: what's lent goes to their chequing
        // account, not to earn income from a business or property (s. 20(1)(c)(i)).
        for (var i : interestPaid) {
            interestIncome(flows, i);
            i.findFrom()
                    .filter(_ -> i.paidInPlan())
                    .ifPresent(from -> flows.add(HouseholdFlow.RepaidToCorporation.builder()
                            .date(i.date())
                            .amount(i.amount())
                            .fromAccountId(from)
                            .personId(i.shareholderId())
                            .corporationId(i.corporationId())
                            .debtAccountId(i.accountId())
                            .deductible(false)
                            .build()));
        }
        benefits.forEach(b -> flows.add(HouseholdFlow.TaxableBenefit.builder()
                .date(b.date())
                .amount(b.amount())
                .personId(b.personId())
                .employee(false)
                .payerId(b.corporationId())
                .tables(b.tables())
                .build()));
        included.forEach(i -> flows.add(HouseholdFlow.TaxableBenefit.builder()
                .date(i.date())
                .amount(i.amount())
                .personId(i.personId())
                .employee(false)
                .payerId(i.corporationId())
                .build()));
    }

    /**
     * The corporation's income at each of its year ends it accrued to before paid (s. 12(3)), owed to it until paid, no
     * cash moving; the rest, and the cash, the day paid where that's in the plan.
     */
    private static void interestIncome(PlanFlows flows, ShareholderDebts.InterestPaid i) {
        var paid = CorporateFlow.InterestFromShareholder.builder()
                .date(i.date())
                .amount(i.amount())
                .income(i.income())
                .corporationId(i.corporationId())
                .debtAccountId(i.accountId())
                .build();
        i.accrued()
                .forEach(a -> flows.add(paid.toBuilder()
                        .date(a.date())
                        .amount(Money.ZERO)
                        .income(a.income())
                        .build()));
        if (i.paidInPlan()) {
            flows.add(paid);
        }
    }

    private static void repaid(PlanFlows flows, ShareholderDebts.Repaid r, Money amount, boolean deductible) {
        if (amount.isPositive()) {
            flows.add(HouseholdFlow.RepaidToCorporation.builder()
                    .date(r.date())
                    .amount(amount)
                    .fromAccountId(r.from())
                    .personId(r.shareholderId())
                    .corporationId(r.corporationId())
                    .debtAccountId(r.accountId())
                    .deductible(deductible)
                    .build());
        }
    }
}
