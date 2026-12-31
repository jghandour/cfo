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
 * A survivor has no spouse or common-law partner (OAS Act s. 2 "survivor"; s. 21(1)), so their request names none:
 * reported on spouse.
 */
@Documented
@Constraint(validatedBy = SurvivorWithoutSpouse.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SurvivorWithoutSpouse {

    String message() default "must be NONE for a survivor";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SurvivorWithoutSpouse, GisRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getApplicant() != GisRequest.Applicant.SURVIVOR
                    || request.getSpouse() == null
                    || request.getSpouse() == GisRequest.Spouse.NONE) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "spouse");
            return false;
        }
    }
}
