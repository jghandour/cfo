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
 * The basic threshold amount counts fewer supplies than the total threshold amount (Streamlined Accounting (GST/HST)
 * Regulations s. 2(2): only those made in Canada; s. 2(3)(a): wherever made), so basicThresholdSupplies is at most
 * priorRevenue where both are of one period: an election in effect at the year's start, whose threshold period is last
 * fiscal year (s. 15(3)(b)). Under (a) the registrant may rely on another four quarters. Reported on
 * basicThresholdSupplies.
 */
@Documented
@Constraint(validatedBy = BasicThresholdSuppliesWithinRevenue.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface BasicThresholdSuppliesWithinRevenue {

    String message() default "must not be more than priorRevenue, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BasicThresholdSuppliesWithinRevenue, HstRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || !request.isQuickMethodElected()
                    || !request.findBasicThresholdSupplies()
                            .flatMap(basic -> request.findPriorRevenue().map(basic::isGreaterThan))
                            .orElse(false)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "basicThresholdSupplies");
            return false;
        }
    }
}
