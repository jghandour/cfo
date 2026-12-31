package com.jagsits.financial.personal.attribution;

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
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;
import org.jspecify.annotations.Nullable;

/**
 * Each period, and each person's spouse and living apart periods, is within the year, ends on or after it starts, and
 * starts after the one before it ends.
 */
@Documented
@Constraint(validatedBy = PeriodsInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface PeriodsInTheYear {

    String message() default "must be within the year, in order, none overlapping";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PeriodsInTheYear, CorporateAttributionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateAttributionRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getYear() == null) {
                return true;
            }
            Year year = request.getYear();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            String message = context.getDefaultConstraintMessageTemplate();
            inYear(
                    year,
                    request.getPeriods(),
                    CorporateAttributionRequest.Period::getStartDate,
                    CorporateAttributionRequest.Period::getEndDate,
                    k -> violations.at(message, "periods", k, "startDate"));
            var persons = request.getPersons();
            for (int i = 0; persons != null && i < persons.size(); i++) {
                var person = persons.get(i);
                if (person == null) {
                    continue;
                }
                int at = i;
                inYear(
                        year,
                        person.getSpousePeriods(),
                        CorporateAttributionRequest.Dates::getStartDate,
                        CorporateAttributionRequest.Dates::getEndDate,
                        k -> violations.at(message, "persons", at, "spousePeriods", k, "startDate"));
                inYear(
                        year,
                        person.getLivingApartPeriods(),
                        CorporateAttributionRequest.Dates::getStartDate,
                        CorporateAttributionRequest.Dates::getEndDate,
                        k -> violations.at(message, "persons", at, "livingApartPeriods", k, "startDate"));
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static <T> void inYear(
                Year year,
                @Nullable List<T> periods,
                Function<T, @Nullable LocalDate> start,
                Function<T, @Nullable LocalDate> end,
                IntConsumer refuse) {
            if (periods == null) {
                return;
            }
            LocalDate previousEnd = null;
            for (int k = 0; k < periods.size(); k++) {
                var period = periods.get(k);
                LocalDate first = period == null ? null : start.apply(period);
                LocalDate last = period == null ? null : end.apply(period);
                if (first == null || last == null) {
                    previousEnd = null;
                    continue;
                }
                boolean within =
                        Year.from(first).equals(year) && Year.from(last).equals(year) && !last.isBefore(first);
                boolean inOrder = previousEnd == null || first.isAfter(previousEnd);
                if (!within || !inOrder) {
                    refuse.accept(k);
                }
                previousEnd = last;
            }
        }
    }
}
