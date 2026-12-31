package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The net capital losses claimed are at most those the estate has (s. 111(3)(a)). Its limit of the s. 3(b) amount "in
 * respect of" the trust (s. 111(1.1)(a)(i)) is the return's, which takes the claim down to it ("the amount that may be
 * deducted ... is ... the lesser of"), the whole claim used up all the same (s. 111(3)(a)(i.1)). Reported on
 * netCapitalLossDeduction.
 */
@Documented
@Constraint(validatedBy = NetCapitalLossDeductionWithinLimit.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface NetCapitalLossDeductionWithinLimit {

    String message() default "must not be more than netCapitalLosses";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NetCapitalLossDeductionWithinLimit, EstateIncomeTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            var claimed = request == null ? null : request.getNetCapitalLossDeduction();
            var losses = request == null ? null : request.getNetCapitalLosses();
            if (claimed == null
                    || losses == null
                    || losses.values().stream().anyMatch(v -> v == null)
                    || !claimed.isGreaterThan(Money.sum(losses.values()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "netCapitalLossDeduction");
            return false;
        }
    }
}
