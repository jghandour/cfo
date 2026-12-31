package com.jagsits.financial.personal.registered;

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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The year is one the stored prescribed factors are the Regulations' for: an earlier year's minimum was worked on
 * factors that aren't stored (Income Tax Regulations s. 7308 as it read then), so it is refused, never worked on a
 * later year's (docs/model/conventions.md, Published and projected years). Reported on year. A LIF's year is held to
 * its maximum's tables, stored from a later year, so it isn't refused twice.
 */
@Documented
@Constraint(validatedBy = FromFirstFactorsYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface FromFirstFactorsYear {

    String message() default "must be a year the minimum's factors are stored for";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<FromFirstFactorsYear, WithdrawalLimitsRequest> {

        private final RrifMinimumRules rates;

        @Override
        public boolean isValid(@Nullable WithdrawalLimitsRequest request, ConstraintValidatorContext context) {
            Year first = rates.firstYear();
            if (request == null
                    || request instanceof WithdrawalLimitsRequest.Lif
                    || request.findYear().filter(year -> year.isBefore(first)).isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .parameter("first", first)
                    .at("must be {first} or later: no earlier year's factors are stored", "year");
            return false;
        }
    }
}
