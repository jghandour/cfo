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
import org.jspecify.annotations.Nullable;

/**
 * The contributions made before the year of 16 and not withdrawn (CESR s. 4(1)(c)(i)), at the beginning of the year,
 * are among the contributions made in the years before it (ITA s. 204.9(1)): never more than the prior lifetime
 * contributions.
 */
@Documented
@Constraint(validatedBy = BeforeYearOf16WithinLifetime.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface BeforeYearOf16WithinLifetime {

    String message() default "is more than priorLifetimeContributions, the contributions made before the year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BeforeYearOf16WithinLifetime, RespRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable RespRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPriorLifetimeContributions() == null) {
                return true;
            }
            var before = request.findContributionsBeforeYearOf16NotWithdrawn();
            if (before.isEmpty() || !before.get().isGreaterThan(request.getPriorLifetimeContributions())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .at(context.getDefaultConstraintMessageTemplate(), "contributionsBeforeYearOf16NotWithdrawn");
            return false;
        }
    }
}
