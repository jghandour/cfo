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
 * A spouse's statement of estimated income needs a spouse (OAS Act s. 14(2) to (6): "an applicant's spouse or
 * common-law partner"). Reported on spouseEstimatedIncome.
 */
@Documented
@Constraint(validatedBy = SpouseEstimateWithSpouse.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SpouseEstimateWithSpouse {

    String message() default "needs a spouse";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SpouseEstimateWithSpouse, GisRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.findSpouseEstimatedIncome().isEmpty()
                    || request.getSpouse() != GisRequest.Spouse.NONE
                    || request.findSpouseInformation().isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "spouseEstimatedIncome");
            return false;
        }
    }
}
