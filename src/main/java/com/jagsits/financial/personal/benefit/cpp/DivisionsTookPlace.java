package com.jagsits.financial.personal.benefit.cpp;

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
 * A division with no tookPlace is taken as before the person reached 65 and before the first payment, so it's given
 * where it can't be: where its to isn't before the year the person reaches 65 and the first payment's (EACH_AGE: the
 * year they reach the earliest age, every start's first payment at or after it). Reported on each one's tookPlace.
 */
@Documented
@Constraint(validatedBy = DivisionsTookPlace.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DivisionsTookPlace {

    String message() default "must not be null";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<DivisionsTookPlace, CppEstimateRequest> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getBirthDate() == null
                    || !(request.getSource() instanceof CppEarningsRecord record)
                    || record.getDivisions() == null) {
                return true;
            }
            Year before = before(request);
            if (before == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var divisions = record.getDivisions();
            for (int i = 0; i < divisions.size(); i++) {
                var division = divisions.get(i);
                if (division == null
                        || division.getTo() == null
                        || division.findTookPlace().isPresent()
                        || division.getTo().isBefore(before)) {
                    continue;
                }
                violations.at(context.getDefaultConstraintMessageTemplate(), "source", "divisions", i, "tookPlace");
            }
            return violations.none();
        }

        /** The year a division with no month must end before; empty: no start to judge it by. */
        private @Nullable Year before(CppEstimateRequest request) {
            return switch (request.getStarts()) {
                case null -> null;
                case CppCalculator.EachAge _ ->
                    Year.from(rules.firstPaymentAt(request.getBirthDate(), rules.earliestAge()));
                case CppCalculator.OneStart one -> {
                    if (one.getFirstPayment() == null) {
                        yield null;
                    }
                    Year reaches65 = Year.from(rules.firstPaymentAt(request.getBirthDate(), rules.standardAge()));
                    Year first = Year.from(one.getFirstPayment());
                    yield first.isBefore(reaches65) ? first : reaches65;
                }
            };
        }
    }
}
