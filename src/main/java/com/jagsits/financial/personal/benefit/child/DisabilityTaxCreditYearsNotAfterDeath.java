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
import java.time.Year;

/**
 * No disability tax credit year after the child's death's: no amount may be deducted under ITA s. 118.3 for a year the
 * child didn't live in, the year after a death from July 1 having the year of death's by s. 122.62(12) alone. Reported
 * on disabilityTaxCreditYears.
 */
@Documented
@Constraint(validatedBy = DisabilityTaxCreditYearsNotAfterDeath.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DisabilityTaxCreditYearsNotAfterDeath {

    String message() default "must not be after the year of died";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<DisabilityTaxCreditYearsNotAfterDeath, Child> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Child child, ConstraintValidatorContext context) {
            if (child == null || child.getDisabilityTaxCreditYears() == null) {
                return true;
            }
            var years = child.getDisabilityTaxCreditYears();
            if (child.findDied()
                    .map(Year::from)
                    .filter(death -> years.stream().anyMatch(year -> year != null && year.isAfter(death)))
                    .isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "disabilityTaxCreditYears");
            return false;
        }
    }
}
