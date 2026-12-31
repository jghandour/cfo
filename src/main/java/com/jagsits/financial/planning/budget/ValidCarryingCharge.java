package com.jagsits.financial.planning.budget;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.flow.TaxCharacter;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A carrying charge is the household's own expense, deducted as one: not paid by a corporation, nor a medical expense
 * or a donation, claimed as credits.
 */
@Documented
@Constraint(validatedBy = ValidCarryingCharge.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidCarryingCharge {

    String message() default "must not be set on an expense paid by a corporation, medical or a donation";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidCarryingCharge, Expense> {

        @Override
        public boolean isValid(Expense expense, ConstraintValidatorContext context) {
            if (expense.findCarryingChargeFor().isEmpty()
                    || (expense.findPaidBy().isEmpty() && expense.taxCharacter() == TaxCharacter.NON_TAXABLE)) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "carryingChargeFor");
            return false;
        }
    }
}
