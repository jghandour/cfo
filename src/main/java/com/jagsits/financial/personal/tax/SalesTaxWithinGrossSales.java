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
 * T2125 amount 3B (3I) is "included in amount 3A" (3H), so not more than it. Reported on salesTaxAndAdjustments.
 */
@Documented
@Constraint(validatedBy = SalesTaxWithinGrossSales.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SalesTaxWithinGrossSales {

    String message() default "must not be more than grossSales, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SalesTaxWithinGrossSales, PersonalTaxRequest.T2125> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.T2125 form, ConstraintValidatorContext context) {
            if (form == null
                    || form.getSalesTaxAndAdjustments() == null
                    || form.getGrossSales() == null
                    || !form.getSalesTaxAndAdjustments().isGreaterThan(form.getGrossSales())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "salesTaxAndAdjustments");
            return false;
        }
    }
}
