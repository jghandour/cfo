package com.jagsits.financial.planning.household.business;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.validation.Violations;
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
 * Validates proprietorship-specific constraints on {@link Business}: running costs are deducted only from
 * {@code BUSINESS_INCOME}, and employer-only expense categories are refused.
 */
@Documented
@Constraint(validatedBy = ValidBusiness.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidBusiness {

    String message() default "is not valid for a sole proprietorship";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidBusiness, Business> {

        private static final Set<ExpenseCategory> DISALLOWED_CATEGORIES = EnumSet.of(
                ExpenseCategory.PRIVATE_HEALTH_SERVICES_PLAN,
                ExpenseCategory.STAFF_EVENT,
                ExpenseCategory.REMOTE_WORK_SITE);

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Business business, ConstraintValidatorContext context) {
            if (business == null) {
                return true;
            }
            var violations = new Violations(context);
            var costs = business.getRunningCosts();
            if (costs != null) {
                for (int i = 0; i < costs.size(); i++) {
                    var cost = costs.get(i);
                    if (cost == null) {
                        continue;
                    }
                    if (cost.findDeductibleFrom()
                            .filter(from -> from != DeductibleFrom.BUSINESS_INCOME)
                            .isPresent()) {
                        violations.at(
                                "must be BUSINESS_INCOME for a sole proprietorship",
                                "runningCosts",
                                i,
                                "deductibleFrom");
                    }
                    if (cost.getCategory() != null && DISALLOWED_CATEGORIES.contains(cost.getCategory())) {
                        violations.at("is not allowed for a sole proprietorship", "runningCosts", i, "category");
                    }
                }
            }
            return violations.none();
        }
    }
}
