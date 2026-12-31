package com.jagsits.financial.corporate.association;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.TaxYear;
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
 * The taxation year's days: {@code taxYearStart} and {@code taxYearEnd} given together, the end on or after the start,
 * in 2000 to 2200 and in {@code year} where it is given, and no longer than a fiscal period can be, 53 weeks (ITA s.
 * 249.1(1)(a)).
 */
@Documented
@Constraint(validatedBy = TaxYearDays.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface TaxYearDays {

    String message() default "must be a taxation year's days";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TaxYearDays, AssociationRequest> {

        private static final int EARLIEST_YEAR = 2000;
        private static final int LATEST_YEAR = 2200;

        @Override
        public boolean isValid(@Nullable AssociationRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var start = request.findTaxYearStart();
            var end = request.findTaxYearEnd();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (start.isPresent() != end.isPresent()) {
                if (start.isEmpty()) {
                    violations.at("must be given with taxYearEnd", "taxYearStart");
                } else {
                    violations.at("must be given with taxYearStart", "taxYearEnd");
                }
            } else if (start.isPresent()) {
                var firstDay = start.get();
                var lastDay = end.get();
                int endYear = lastDay.getYear();
                if (lastDay.isBefore(firstDay)) {
                    violations.at("must be on or after taxYearStart", "taxYearEnd");
                } else if (endYear < EARLIEST_YEAR || endYear > LATEST_YEAR) {
                    violations.at("must end between 2000 and 2200", "taxYearEnd");
                } else if (request.findYear()
                        .filter(y -> !Year.from(lastDay).equals(y))
                        .isPresent()) {
                    violations.at("must end in year", "taxYearEnd");
                } else if (TaxYear.builder()
                        .start(firstDay)
                        .end(lastDay)
                        .build()
                        .isLongerThanAFiscalPeriod()) {
                    violations.at("must be within 53 weeks of taxYearStart (ITA s. 249.1(1)(a))", "taxYearEnd");
                }
            }
            return violations.none();
        }
    }
}
