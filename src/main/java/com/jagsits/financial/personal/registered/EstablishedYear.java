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

/**
 * The year a fund was established, against the request's year: not after it, exactly it when firstYear says so
 * (yearEstablished); a transferring fund's earnings only in the year after it (where the fund's jurisdiction counts
 * them; lastYearTransferringFundEarnings).
 */
@Documented
@Constraint(validatedBy = EstablishedYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EstablishedYear {

    String message() default "must be the year after the fund was established (yearEstablished)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EstablishedYear, WithdrawalLimitsRequest.Lif> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(WithdrawalLimitsRequest.Lif request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var year = request.findYear();
            var established = request.findYearEstablished();
            if (year.isPresent()
                    && established.isPresent()
                    && (established.get().isAfter(year.get())
                            || established.get().equals(year.get()) != request.isFirstYear())) {
                violations.at(
                        established.get().isAfter(year.get())
                                ? "must not be after the year"
                                : "must be the year exactly when firstYear is true",
                        "yearEstablished");
            }
            var transferring = request.getLastYearTransferringFundEarnings();
            if (transferring != null
                    && !transferring.isZero()
                    && (request.isFirstYear()
                            || established.isEmpty()
                            || (year.isPresent() && !request.isYearAfterEstablished(year.get())))) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "lastYearTransferringFundEarnings");
            }
            return violations.none();
        }
    }
}
