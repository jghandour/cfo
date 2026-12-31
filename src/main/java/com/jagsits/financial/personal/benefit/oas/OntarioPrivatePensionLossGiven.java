package com.jagsits.financial.personal.benefit.oas;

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
 * A pension's loss says whether it is of private pension income, the only loss the Ontario Guaranteed Annual Income
 * Act's s. 6(3) and (5) reach. Reported on {@code privatePensionLoss}.
 */
@Documented
@Constraint(validatedBy = OntarioPrivatePensionLossGiven.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface OntarioPrivatePensionLossGiven {

    String message() default "must not be null for a pension's loss (s. 6(3), (5): a loss of private pension income)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OntarioPrivatePensionLossGiven, OntarioEstimatedIncome> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OntarioEstimatedIncome statement, ConstraintValidatorContext context) {
            if (statement == null
                    || statement.getEvent() == null
                    || statement.getEvent().ceases()
                    || statement.findPrivatePensionLoss().isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "privatePensionLoss");
            return false;
        }
    }
}
