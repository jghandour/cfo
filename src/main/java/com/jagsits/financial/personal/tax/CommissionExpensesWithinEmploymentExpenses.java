package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A commission employee's expenses are part of line 22900, so not more than it (T691 lines 69 and 70). Reported on
 * the commission employee's expenses.
 */
@Documented
@Constraint(validatedBy = CommissionExpensesWithinEmploymentExpenses.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CommissionExpensesWithinEmploymentExpenses {

    String message() default "must not be more than employmentExpenses, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator
            implements ConstraintValidator<CommissionExpensesWithinEmploymentExpenses, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || person.getCommissionEmployeeExpenses() == null
                    || person.getEmploymentExpenses() == null
                    || !person.getCommissionEmployeeExpenses().isGreaterThan(person.getEmploymentExpenses())) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "commissionEmployeeExpenses");
            return false;
        }
    }
}
