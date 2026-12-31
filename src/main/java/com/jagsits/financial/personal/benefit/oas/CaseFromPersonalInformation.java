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
 * With personalInformation the calculator works out each month's case, so the request gives none of its own
 * (applicant, spouse, spousePensionFrom, spouseBenefitInPeriod); a spouse's or a deceased spouse's facts come only with
 * the applicant's, and a survivor (s. 2) has no spouse.
 */
@Documented
@Constraint(validatedBy = CaseFromPersonalInformation.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CaseFromPersonalInformation {

    String message() default "is worked out from personalInformation";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CaseFromPersonalInformation, GisRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (request.findPersonalInformation().isEmpty()) {
                if (request.findSpouseInformation().isPresent()) {
                    violations.at("needs personalInformation", "spouseInformation");
                }
                if (request.findDeceasedSpouse().isPresent()) {
                    violations.at("needs personalInformation", "deceasedSpouse");
                }
                return violations.none();
            }
            String message = context.getDefaultConstraintMessageTemplate();
            if (request.getApplicant() == GisRequest.Applicant.SURVIVOR) {
                violations.at(message, "applicant");
            }
            if (request.getSpouse() != GisRequest.Spouse.NONE) {
                violations.at(message, "spouse");
            }
            if (request.findSpousePensionFrom().isPresent()) {
                violations.at(message, "spousePensionFrom");
            }
            if (request.isSpouseBenefitInPeriod()) {
                violations.at(message, "spouseBenefitInPeriod");
            }
            if (request.findSpouseInformation().isPresent()
                    && request.findDeceasedSpouse().isPresent()) {
                violations.at("must be empty for a survivor's request, who has no spouse", "deceasedSpouse");
            }
            return violations.none();
        }
    }
}
