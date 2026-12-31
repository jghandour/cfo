package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.budget.Payment;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * Expenses (or parts) a corporation pays go to it; the household pays the rest. A part the corporation reimburses the
 * household pays too, and the corporation books it against the payer's shareholder loan. A transfer goes to the owner
 * of its accounts: the household, or the corporation both belong to.
 */
@Builder(toBuilder = true)
record BudgetFlows(DatedPlan plan, List<BudgetYear> years) implements FlowContributor {

    BudgetFlows {
        requireNonNull(plan);
        years = List.copyOf(years);
    }

    @Override
    public void addTo(PlanFlows flows) {
        Map<AccountId, Account> byId = plan.request().getAccounts().stream().collect(toMap(Account::getId, a -> a));
        var householdCashFlow =
                CashAccount.getCashFlowAccount(plan.request().getAccounts()).getId();
        var corporate = new HashMap<AccountId, CorporationId>();
        plan.request()
                .getCorporations()
                .forEach(c -> c.getAccounts().forEach(a -> corporate.put(a.getId(), c.getId())));
        years.forEach(y -> y.payments().forEach(p -> {
            switch (p) {
                case Payment.Transfer t -> {
                    var corporation = corporate.get(t.toAccountId());
                    if (corporation != null) {
                        flows.add(CorporateFlow.Transfer.builder()
                                .date(t.date())
                                .amount(t.amount())
                                .corporationId(corporation)
                                .fromAccountId(t.fromAccountId())
                                .toAccountId(t.toAccountId())
                                .origin(FlowOrigin.SCHEDULED)
                                .dayAmount(t.dayAmount())
                                .build());
                        return;
                    }
                    flows.add(HouseholdFlow.Transfer.builder()
                            .date(t.date())
                            .amount(t.amount())
                            .fromAccountId(t.fromAccountId())
                            .toAccountId(t.toAccountId())
                            .transferId(t.transferId())
                            .character(requireNonNull(byId.get(t.toAccountId()), t.toAccountId()::value)
                                    .depositCharacter())
                            .dayAmount(t.dayAmount())
                            .rrspWithdrawal(t.rrspWithdrawal())
                            .fhsaQualifyingWithdrawal(t.fhsaQualifyingWithdrawal())
                            .childBenefits(t.childBenefits())
                            .build());
                }
                case Payment.CorporateExpense c -> paidByCorporation(flows, c);
                case Payment.CarryingCharge c ->
                    flows.add(HouseholdFlow.CarryingCharge.builder()
                            .date(c.date())
                            .amount(c.amount())
                            .fromAccountId(c.fromAccountId())
                            .expenseId(c.expenseId())
                            .forAccountId(c.forAccountId())
                            .build());
                case Payment.Expense e ->
                    flows.add(HouseholdFlow.Expense.builder()
                            .date(e.date())
                            .amount(e.amount())
                            .fromAccountId(byId.containsKey(e.fromAccountId()) ? e.fromAccountId() : householdCashFlow)
                            .dayAmount(e.dayAmount())
                            .inKind(e.inKind())
                            .expenseId(e.expenseId())
                            .character(e.character())
                            .donor(e.donor())
                            .forPersonId(e.forPersonId())
                            .medicalKind(e.medicalKind())
                            .careOrSupervision(e.careOrSupervision())
                            .schoolCost(e.schoolCost())
                            .build());
            }
        }));
    }

    private void paidByCorporation(PlanFlows flows, Payment.CorporateExpense p) {
        var corporation = p.paidById();
        var loan = p.reimbursed()
                ? plan.getShareholderLoan(corporation, p.fromAccountId()).getId()
                : null;
        flows.add(CorporateFlow.Expense.builder()
                .date(p.date())
                .amount(p.amount())
                .corporationId(corporation)
                .expenseId(p.expenseId())
                .character(
                        p.character(plan.request().getCorporation(corporation).expensesDeductibleFrom(p.date())))
                .fromAccountId(p.inKind() ? p.fromAccountId() : null)
                .inKind(p.inKind())
                .employeeBenefit(p.employeeBenefit())
                .loanAccountId(loan)
                .employee(p.employeeBenefit() ? p.findTaxableBenefitTo().orElse(null) : null)
                .convention(!p.donation()
                        && !p.inKind()
                        && p.findTaxableBenefitTo().isEmpty()
                        && p.paidBy().getCategory() == ExpenseCategory.CONVENTION)
                .build());
        if (loan != null) {
            flows.add(HouseholdFlow.PaidForCorporation.builder()
                    .date(p.date())
                    .amount(p.amount())
                    .fromAccountId(p.fromAccountId())
                    .corporationId(corporation)
                    .expenseId(p.expenseId())
                    .loanAccountId(loan)
                    .build());
        }
        p.findTaxableBenefitTo()
                .ifPresent(person -> flows.add(HouseholdFlow.TaxableBenefit.builder()
                        .date(p.date())
                        .amount(p.amount())
                        .personId(person)
                        .employee(p.employeeBenefit())
                        .payerId(corporation)
                        .build()));
    }
}
