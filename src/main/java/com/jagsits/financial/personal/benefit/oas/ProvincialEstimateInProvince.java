package com.jagsits.financial.personal.benefit.oas;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * A statement of estimated income for the province's top-up is the request's province's (another province's top-up
 * doesn't read it), and its event is one the province's Act gives a statement for in the asked month's payment
 * period. Reported on the statement, or its month.
 */
@Documented
@Constraint(validatedBy = ProvincialEstimateInProvince.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ProvincialEstimateInProvince {

    String message() default "must be the request's province's, {province}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ProvincialEstimateInProvince, GisRequest> {

        private static final String NOT_FOR_THE_PERIOD =
                "is in none of the months for which the province's Act gives a statement for the payment period"
                        + " from {from}";

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getProvince() == null) {
                return true;
            }
            var violations = new Violations(context);
            check(
                    request,
                    request.findProvincialEstimatedIncome().orElse(null),
                    violations,
                    "provincialEstimatedIncome");
            check(
                    request,
                    request.findSpouseProvincialEstimatedIncome().orElse(null),
                    violations,
                    "spouseProvincialEstimatedIncome");
            request.findPaid()
                    .flatMap(GisRequest.Paid::findProvincialEstimatedIncome)
                    .ifPresent(s -> check(request, s, violations, "paid", "provincialEstimatedIncome"));
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void check(
                GisRequest request,
                GisRequest.@Nullable ProvincialEstimatedIncome statement,
                Violations violations,
                Object... path) {
            if (statement == null) {
                return;
            }
            if (statement.province() != request.getProvince()) {
                violations.parameter("province", request.getProvince()).at(violations.defaultMessage(), path);
                return;
            }
            if (statement.month() == null
                    || (request.findMonth().isEmpty() && request.findYear().isEmpty())) {
                return;
            }
            var period = BenefitYear.of(request.askedMonth());
            if (statement.isFor(period)) {
                return;
            }
            var monthPath = new Object[path.length + 1];
            System.arraycopy(path, 0, monthPath, 0, path.length);
            monthPath[path.length] = "month";
            violations.parameter("from", period.firstMonth()).at(NOT_FOR_THE_PERIOD, monthPath);
        }
    }
}
