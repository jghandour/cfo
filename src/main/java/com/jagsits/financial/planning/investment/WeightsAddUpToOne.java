package com.jagsits.financial.planning.investment;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** Exactly 1. Reported on the weights. */
@Documented
@Constraint(validatedBy = WeightsAddUpToOne.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WeightsAddUpToOne {

    String message() default "shares must add up to 1";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WeightsAddUpToOne, TargetWeightsTrading> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TargetWeightsTrading trading, ConstraintValidatorContext context) {
            if (trading == null || trading.getWeights() == null) {
                return true;
            }
            Rate total = Rate.ZERO;
            for (var weight : trading.getWeights()) {
                if (weight == null || weight.getShare() == null) {
                    return true;
                }
                total = total.plus(weight.getShare());
            }
            if (total.compareTo(Rate.ONE) == 0) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "weights");
            return false;
        }
    }
}
