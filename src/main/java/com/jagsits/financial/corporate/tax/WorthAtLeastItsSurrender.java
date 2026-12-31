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
 * A wind-up's policy is worth at least what its surrender pays (s. 148(9) "value"): whoever holds it can surrender it
 * for that. Reported on its fairMarketValue.
 */
@Documented
@Constraint(validatedBy = WorthAtLeastItsSurrender.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WorthAtLeastItsSurrender {

    String message() default "must be at least its cash surrender value: its holder can surrender it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WorthAtLeastItsSurrender, WindUpYear.LifeInsurancePolicy> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(WindUpYear.LifeInsurancePolicy policy, ConstraintValidatorContext context) {
            if (policy == null || policy.getCashSurrenderValue() == null) {
                return true;
            }
            var value = policy.findFairMarketValue();
            if (value.isEmpty() || !value.get().isLessThan(policy.getCashSurrenderValue())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "fairMarketValue");
            return false;
        }
    }
}
