package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * In the year the beneficiary attains 16 or 17 a contribution earns a grant only on CESR s. 4(1)(c)(i)'s $2,000 of
 * contributions made before the year of 16 and not withdrawn, or (ii)'s four years before it of $100: facts no other
 * figure of the request gives (the prior lifetime contributions hold the year of 16's in the year of 17, and never net
 * a withdrawal), so in those years both are given.
 */
@Documented
@Constraint(validatedBy = BeforeYearOf16Given.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface BeforeYearOf16Given {

    String message() default "is required in the year the beneficiary attains 16 or 17 (CESR s. 4(1)(c))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<BeforeYearOf16Given, RespRequest> {

        private final RespRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable RespRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getBirthDate() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            int age =
                    request.findYear().get().getValue() - request.getBirthDate().getYear();
            if (!rules.age16And17Ages().contains(age)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            String message = context.getDefaultConstraintMessageTemplate();
            if (request.findContributionsBeforeYearOf16NotWithdrawn().isEmpty()) {
                violations.at(message, "contributionsBeforeYearOf16NotWithdrawn");
            }
            if (request.findYearsWithMin100BeforeAge16().isEmpty()) {
                violations.at(message, "yearsWithMin100BeforeAge16");
            }
            return violations.none();
        }
    }
}
