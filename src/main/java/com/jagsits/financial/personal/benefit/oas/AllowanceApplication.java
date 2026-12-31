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
import java.time.Year;
import org.jspecify.annotations.Nullable;

/**
 * An Allowance application's facts agree: the day it was received with no approval given as well (the approval is
 * worked out from it), and the day on or after the birth and not after the asked year.
 */
@Documented
@Constraint(validatedBy = AllowanceApplication.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AllowanceApplication {

    String message() default "must be empty when allowanceApproved is given";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AllowanceApplication, GisRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var year = request.findMonth().map(Year::from).or(request::findYear).orElse(null);
            check(
                    violations,
                    context.getDefaultConstraintMessageTemplate(),
                    request.findPersonalInformation().orElse(null),
                    "personalInformation",
                    year);
            check(
                    violations,
                    context.getDefaultConstraintMessageTemplate(),
                    request.findSpouseInformation().orElse(null),
                    "spouseInformation",
                    year);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void check(
                Violations violations,
                String defaultMessage,
                GisRequest.@Nullable PersonalInformation person,
                String field,
                @Nullable Year year) {
            if (person == null) {
                return;
            }
            var received = person.findAllowanceApplicationReceived().orElse(null);
            if (received == null) {
                return;
            }
            if (person.findAllowanceApproved().isPresent()) {
                violations.at(defaultMessage, field, "allowanceApplicationReceived");
            } else if (person.getBirthDate() != null && received.isBefore(person.getBirthDate())) {
                violations.at("must not be before birthDate", field, "allowanceApplicationReceived");
            } else if (year != null && Year.from(received).isAfter(year)) {
                violations.at("must not be after the year asked", field, "allowanceApplicationReceived");
            }
        }
    }
}
