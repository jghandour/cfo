package com.jagsits.financial.planning.trust;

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

/** At most 1: what isn't paid out is kept. Reported on the shares. */
@Documented
@Constraint(validatedBy = SharesAddUpToAtMostOne.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SharesAddUpToAtMostOne {

    String message() default "must add up to at most 1";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SharesAddUpToAtMostOne, SharesAllocation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAllocation allocation, ConstraintValidatorContext context) {
            if (allocation == null || allocation.getShares() == null) {
                return true;
            }
            Rate total = Rate.ZERO;
            for (var share : allocation.getShares()) {
                if (share == null || share.getShare() == null) {
                    return true;
                }
                total = total.plus(share.getShare());
            }
            if (total.compareTo(Rate.ONE) <= 0) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "shares");
            return false;
        }
    }
}
