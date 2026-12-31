package com.jagsits.financial.planning.budget;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.common.PlanAmount;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.EnumSet;
import java.util.Set;

/**
 * Medical and child care expenses name who they are for ({@code forPersonId}); other expenses leave it out.
 * {@code medicalKind} (other than {@code OTHER}) and {@code careOrSupervision} apply only to {@code MEDICAL_EXPENSE}.
 * An {@code inKind} gift of publicly traded securities requires {@code DONATION}, a {@code fromAccountId}, and (when
 * paid by a corporation) full {@code paidBy.share} ({@code 1}), {@code DIRECT} payment, and no
 * {@code paidBy.taxableBenefitToId}. A {@code BALANCE} expense requires {@code fromAccountId} and cannot be used with
 * {@code inKind}, {@code schoolCost}, {@code carryingChargeFor}, {@code paidBy}, or {@code businessPart}.
 */
@Documented
@Constraint(validatedBy = ValidExpenseCredit.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidExpenseCredit {

    String message() default "must match the expense's credit";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidExpenseCredit, Expense> {

        private static final Set<ExpenseCategory> DISALLOWED_BUSINESS_CATEGORIES = EnumSet.of(
                ExpenseCategory.PRIVATE_HEALTH_SERVICES_PLAN,
                ExpenseCategory.STAFF_EVENT,
                ExpenseCategory.REMOTE_WORK_SITE);

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Expense expense, ConstraintValidatorContext context) {
            if (expense == null) {
                return true;
            }
            var credit = expense.findCredit().orElse(null);
            boolean isSchoolCost = expense.isSchoolCost();
            boolean needsPerson =
                    credit == Expense.Credit.MEDICAL_EXPENSE || credit == Expense.Credit.CHILD_CARE || isSchoolCost;
            boolean isMedical = credit == Expense.Credit.MEDICAL_EXPENSE;
            var violations = new Violations(context);
            if (isSchoolCost && credit != null) {
                violations.at("must be left out for a school cost", "credit");
            }
            if (needsPerson && expense.findForPersonId().isEmpty()) {
                violations.at("must be given for a medical, child care, or school cost expense", "forPersonId");
            } else if (!needsPerson && expense.findForPersonId().isPresent()) {
                violations.at("must be left out but for a medical, child care, or school cost expense", "forPersonId");
            }
            if (!isMedical
                    && expense.getMedicalKind() != null
                    && expense.getMedicalKind() != MedicalExpenseKind.OTHER) {
                violations.at("must be OTHER but for a medical expense", "medicalKind");
            }
            if (!isMedical && expense.isCareOrSupervision()) {
                violations.at("must be false but for a medical expense", "careOrSupervision");
            }
            if (expense.isInKind()) {
                if (credit != Expense.Credit.DONATION) {
                    violations.at("must be DONATION when inKind is true", "credit");
                }
                if (expense.findFromAccountId().isEmpty()) {
                    violations.at("must be given when inKind is true", "fromAccountId");
                }
                var paidBy = expense.findPaidBy().orElse(null);
                if (paidBy != null) {
                    if (paidBy.getShare() != null && paidBy.getShare().compareTo(Rate.ONE) != 0) {
                        violations.at("must be 1 when inKind is true", "paidBy", "share");
                    }
                    if (paidBy.getMethod() != null && paidBy.getMethod() != PaidByMethod.DIRECT) {
                        violations.at("must be DIRECT when inKind is true", "paidBy", "method");
                    }
                    if (paidBy.findTaxableBenefitTo().isPresent()) {
                        violations.at("must be left out when inKind is true", "paidBy", "taxableBenefitToId");
                    }
                }
            }
            var businessPart = expense.findBusinessPart().orElse(null);
            if (businessPart != null) {
                if (expense.findPaidBy().isPresent()) {
                    violations.at("must not be set with paidBy", "businessPart");
                }
                if (expense.findCarryingChargeFor().isPresent()) {
                    violations.at("must not be set with carryingChargeFor", "businessPart");
                }
                if (isSchoolCost) {
                    violations.at("must not be set on a school cost", "businessPart");
                }
                if (credit == Expense.Credit.MEDICAL_EXPENSE
                        || credit == Expense.Credit.DONATION
                        || credit == Expense.Credit.CHILD_CARE) {
                    violations.parameter("credit", credit).at("must not be set with {credit}", "businessPart");
                }
                if (businessPart.getCategory() != null
                        && DISALLOWED_BUSINESS_CATEGORIES.contains(businessPart.getCategory())) {
                    violations.at("is not allowed for a sole proprietorship", "businessPart", "category");
                }
                if (businessPart.isWorkSpaceInHome() && businessPart.getCategory() == ExpenseCategory.CONVENTION) {
                    violations.at("cannot be true for a convention (ITA s. 20(10))", "businessPart", "workSpaceInHome");
                }
            }
            if (expense.findGivenAmount()
                    .filter(PlanAmount.Balance.class::isInstance)
                    .isPresent()) {
                if (expense.findFromAccountId().isEmpty()) {
                    violations.at("must be given when amount is BALANCE", "fromAccountId");
                }
                if (expense.isInKind()) {
                    violations.at("must be false when amount is BALANCE", "inKind");
                }
                if (isSchoolCost) {
                    violations.at("must be false when amount is BALANCE", "schoolCost");
                }
                if (expense.findCarryingChargeFor().isPresent()) {
                    violations.at("must be left out when amount is BALANCE", "carryingChargeFor");
                }
                if (expense.findPaidBy().isPresent()) {
                    violations.at("must be left out when amount is BALANCE", "paidBy");
                }
                if (businessPart != null) {
                    violations.at("must be left out when amount is BALANCE", "businessPart");
                }
            }
            return violations.none();
        }
    }
}
