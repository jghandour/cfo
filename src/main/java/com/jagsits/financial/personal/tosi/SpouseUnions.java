package com.jagsits.financial.personal.tosi;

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
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A union's days are a spouse's alone (the spouse's and each other spouse's), each in the year, its end after its
 * start: a spouse in the year whose union began or ended before or after it was none in it.
 */
@Documented
@Constraint(validatedBy = SpouseUnions.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface SpouseUnions {

    String message() default "must be in the year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SpouseUnions, TosiRequest> {

        private static final String SPOUSES_ONLY = "is given for a spouse only";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TosiRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getYear() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var report = new Report(
                    new Violations(context), context.getDefaultConstraintMessageTemplate(), request.getYear());
            report.notASpouse(request.getIndividual(), "individual");
            request.findDeceasedSpouse().ifPresent(d -> report.notASpouse(d, "deceasedSpouse"));
            request.findSpouse().ifPresent(s -> report.spouse(s, "spouse", null));
            var others = request.getOtherSpouses();
            for (int k = 0; others != null && k < others.size(); k++) {
                if (others.get(k) != null) {
                    report.spouse(others.get(k), "otherSpouses", k);
                }
            }
            var dividends = request.getDividends();
            for (int k = 0; dividends != null && k < dividends.size(); k++) {
                var dividend = dividends.get(k);
                if (dividend != null) {
                    var from = dividend.findInheritedFrom();
                    if (from.isPresent()) {
                        report.inheritedFrom(from.get(), k);
                    }
                }
            }
            return report.violations.none();
        }

        @RequiredArgsConstructor
        private static final class Report {
            private final Violations violations;
            private final String defaultMessage;
            private final Year year;

            void notASpouse(TosiRequest.@Nullable Individual individual, String field) {
                if (individual == null) {
                    return;
                }
                if (individual.findUnionStartDate().isPresent()) {
                    add(SPOUSES_ONLY, field, null, "unionStartDate");
                }
                if (individual.findUnionEndDate().isPresent()) {
                    add(SPOUSES_ONLY, field, null, "unionEndDate");
                }
            }

            void inheritedFrom(TosiRequest.Individual individual, int dividend) {
                if (individual.findUnionStartDate().isPresent()) {
                    violations.at(SPOUSES_ONLY, "dividends", dividend, "inheritedFrom", "unionStartDate");
                }
                if (individual.findUnionEndDate().isPresent()) {
                    violations.at(SPOUSES_ONLY, "dividends", dividend, "inheritedFrom", "unionEndDate");
                }
            }

            void spouse(TosiRequest.Individual spouse, String field, @Nullable Integer index) {
                var start = spouse.findUnionStartDate();
                var end = spouse.findUnionEndDate();
                if (start.isPresent() && !inTheYear(start.get())) {
                    add(defaultMessage, field, index, "unionStartDate");
                }
                if (end.isPresent() && !inTheYear(end.get())) {
                    add(defaultMessage, field, index, "unionEndDate");
                } else if (end.isPresent() && start.isPresent() && !end.get().isAfter(start.get())) {
                    add("must be after the unionStartDate", field, index, "unionEndDate");
                }
            }

            private boolean inTheYear(LocalDate day) {
                return Year.from(day).equals(year);
            }

            private void add(String message, String field, @Nullable Integer index, String property) {
                if (index == null) {
                    violations.at(message, field, property);
                } else {
                    violations.at(message, field, index, property);
                }
            }
        }
    }
}
