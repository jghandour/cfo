package com.jagsits.financial.hst;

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
 * The goods rate's test compares the cost with the basic threshold amount of the same threshold period (Streamlined
 * Accounting (GST/HST) Regulations s. 15(5)(a), 2(2)): no other figure stands in for it, as priorRevenue (s. 2(3)(a))
 * counts supplies made outside Canada and basic groceries, and may be of another period (s. 15(3)(a)). Reported on
 * basicThresholdSupplies.
 */
@Documented
@Constraint(validatedBy = CostGivenWithBasicThresholdSupplies.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CostGivenWithBasicThresholdSupplies {

    String message() default "must be given with costOfPropertyForSale, of the same threshold period";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CostGivenWithBasicThresholdSupplies, HstRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.findCostOfPropertyForSale().isEmpty()
                    || request.findBasicThresholdSupplies().isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "basicThresholdSupplies");
            return false;
        }
    }
}
