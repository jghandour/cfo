package com.jagsits.financial.planning.budget;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.planning.budget.Expense.PaidBy;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.time.LocalDate;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public sealed interface Payment {

    LocalDate date();

    Money amount();

    AccountId fromAccountId();

    /**
     * An expense, or the household's part of one: the money leaves the plan.
     *
     * @param amount    what it pays, worked out ahead; zero for one worked out on the day
     * @param dayAmount what it pays, worked out on the day from what the books hold (a balance); null: its amount
     * @param character a medical expense, a donation or neither
     */
    @Builder(toBuilder = true)
    record Expense(
            LocalDate date,
            Money amount,
            ExpenseId expenseId,
            AccountId fromAccountId,
            AmountRule.@Nullable DayAmount dayAmount,
            boolean inKind,
            TaxCharacter character,
            @Nullable PersonId donor,
            @Nullable PersonId forPersonId,
            @Nullable MedicalExpenseKind medicalKind,
            boolean careOrSupervision,
            boolean schoolCost,
            com.jagsits.financial.planning.budget.Expense.@Nullable BusinessPart businessPart)
            implements Payment {

        public Expense {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(expenseId);
            requireNonNull(fromAccountId);
            requireNonNull(character);
        }
    }

    /**
     * A corporation's part of an expense.
     *
     * @param fromAccountId reimbursed, who pays it first; inKind, the corporation's non-registered account
     * @param donation      a gift to a charity, the corporation's (deducted from its taxable income)
     * @param inKind        whether qualifying securities leave {@code fromAccountId} directly instead of cash
     * @param paidBy        the corporation, what it is to it, the income it's deducted from, and whom it benefits
     */
    @Builder(toBuilder = true)
    record CorporateExpense(
            LocalDate date,
            Money amount,
            ExpenseId expenseId,
            AccountId fromAccountId,
            boolean donation,
            boolean inKind,
            PaidBy paidBy)
            implements Payment {

        public CorporateExpense {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(expenseId);
            requireNonNull(fromAccountId);
            requireNonNull(paidBy);
        }

        public CorporationId paidById() {
            return paidBy.getCorporationId();
        }

        public boolean reimbursed() {
            return paidBy.getMethod() == PaidByMethod.REIMBURSED;
        }

        public boolean employeeBenefit() {
            return paidBy.isEmployeeBenefit();
        }

        /**
         * What it is to the corporation for tax, deducted, when its paidBy names no income, from {@code otherwise}.
         */
        public TaxCharacter character(DeductibleFrom otherwise) {
            return donation ? TaxCharacter.DONATION : paidBy.corporateCharacter(otherwise);
        }

        public Optional<PersonId> findTaxableBenefitTo() {
            return paidBy.findTaxableBenefitTo();
        }
    }

    @Builder(toBuilder = true)
    record CarryingCharge(
            LocalDate date, Money amount, ExpenseId expenseId, AccountId fromAccountId, AccountId forAccountId)
            implements Payment {

        public CarryingCharge {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(expenseId);
            requireNonNull(fromAccountId);
            requireNonNull(forAccountId);
        }
    }

    /**
     * A transfer from one account to another.
     *
     * @param amount    what it moves, worked out ahead; zero for one worked out on the day
     * @param dayAmount what it moves, worked out on the day from what the books hold (a balance); null: its amount
     */
    @Builder(toBuilder = true)
    record Transfer(
            LocalDate date,
            Money amount,
            TransferId transferId,
            AccountId fromAccountId,
            AccountId toAccountId,
            AmountRule.@Nullable DayAmount dayAmount,
            com.jagsits.financial.planning.budget.Transfer.@Nullable RrspWithdrawal rrspWithdrawal,
            boolean fhsaQualifyingWithdrawal,
            boolean childBenefits)
            implements Payment {

        public Transfer {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(transferId);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
        }
    }
}
