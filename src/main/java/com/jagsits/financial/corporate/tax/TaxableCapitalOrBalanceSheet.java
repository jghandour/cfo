package com.jagsits.financial.corporate.tax;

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
 * The opening gives last year's taxable capital employed in Canada or the balance sheet it's worked out from, not both.
 * Reported on the taxable capital.
 */
@Documented
@Constraint(validatedBy = TaxableCapitalOrBalanceSheet.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface TaxableCapitalOrBalanceSheet {

    String message() default "must be left out with a balanceSheet, which it is worked out from";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TaxableCapitalOrBalanceSheet, Opening> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Opening opening, ConstraintValidatorContext context) {
            if (opening == null
                    || opening.getTaxableCapital() == null
                    || opening.findBalanceSheet().isEmpty()
                    || !opening.getTaxableCapital().isPositive()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "taxableCapital");
            return false;
        }
    }
}
