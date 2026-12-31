package com.jagsits.financial.personal.benefit.child;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** The disability tax credit for every year or by year, not both. Reported on disabilityTaxCreditYears. */
@Documented
@Constraint(validatedBy = DisabilityTaxCreditGivenOnce.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DisabilityTaxCreditGivenOnce {

    String message() default "must be left out with disabilityTaxCredit";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<DisabilityTaxCreditGivenOnce, Child> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Child child, ConstraintValidatorContext context) {
            if (child == null
                    || !child.isDisabilityTaxCredit()
                    || child.getDisabilityTaxCreditYears() == null
                    || child.getDisabilityTaxCreditYears().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "disabilityTaxCreditYears");
            return false;
        }
    }
}
