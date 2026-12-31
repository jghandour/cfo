package com.jagsits.financial.corporate.association;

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
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The first period starts on the taxation year's first day, and each after it later, in the taxation year. */
@Documented
@Constraint(validatedBy = PeriodsInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PeriodsInTheYear {

    String message() default "must be the taxation year's first day";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PeriodsInTheYear, AssociationRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable AssociationRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPeriods() == null) {
                return true;
            }
            var givenYear = request.findYear();
            LocalDate firstDay;
            LocalDate lastDay;
            if (request.findTaxYearStart().isPresent()
                    && request.findTaxYearEnd().isPresent()) {
                firstDay = request.findTaxYearStart().get();
                lastDay = request.findTaxYearEnd().get();
            } else if (givenYear.isPresent()
                    && request.findTaxYearStart().isEmpty()
                    && request.findTaxYearEnd().isEmpty()) {
                firstDay = givenYear.get().atDay(1);
                lastDay = givenYear.get().atMonth(12).atEndOfMonth();
            } else {
                return true; // the days are TaxYearDays' to refuse or the request leaves them to the calculator
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            LocalDate before = null;
            for (int p = 0; p < request.getPeriods().size(); p++) {
                var period = request.getPeriods().get(p);
                if (period == null || period.getStartDate() == null) {
                    continue;
                }
                LocalDate start = period.getStartDate();
                if (p == 0 && !start.equals(firstDay)) {
                    violations.at("must be the taxation year's first day", "periods", p, "startDate");
                } else if (p > 0
                        && (start.isBefore(firstDay)
                                || start.isAfter(lastDay)
                                || (before != null && !start.isAfter(before)))) {
                    violations.at(
                            "must be in the taxation year, after the period before it", "periods", p, "startDate");
                }
                before = start;
            }
            return violations.none();
        }
    }
}
