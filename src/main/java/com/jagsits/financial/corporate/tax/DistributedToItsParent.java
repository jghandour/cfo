package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A subsidiary's property is distributed only to a holder of every share (a parent under s. 88(1), refused otherwise once
 * the request is valid, ParentsOfTheWindUps): what a winding-up distributes to other shareholders (at its market value,
 * s. 69(5)) isn't modelled. Reported on propertyDistributed.
 */
@Documented
@Constraint(validatedBy = DistributedToItsParent.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DistributedToItsParent {

    String message() default
            "must be a parent's that holds every share (s. 88(1); a distribution to other shareholders isn't modelled)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DistributedToItsParent, Subsidiary> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Subsidiary subsidiary, ConstraintValidatorContext context) {
            if (subsidiary == null) {
                return true;
            }
            if (!subsidiary.isPropertyDistributed()
                    || !subsidiary.hasPayoutShare()
                    || subsidiary
                            .findIssuedShares()
                            .filter(i -> i.signum() <= 0)
                            .isPresent()
                    || subsidiary.findShares().filter(s -> s.signum() < 0).isPresent()) {
                return true;
            }
            if (subsidiary.getPayoutRatio().compareTo(Ratio.ONE) == 0) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "propertyDistributed");
            return false;
        }
    }
}
