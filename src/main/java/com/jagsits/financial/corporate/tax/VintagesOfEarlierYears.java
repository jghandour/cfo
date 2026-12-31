package com.jagsits.financial.corporate.tax;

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
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Each corporation's opening non-capital losses and gifts are keyed by the last day of the taxation year each arose
 * or was made in (Schedules 4 and 2, Part 6, "Year of origin"): an earlier taxation year's, so none after the opening's
 * last day, the day before this year starts. Reported on the corporation's opening.nonCapitalLossesByYear or
 * opening.donations.
 */
@Documented
@Constraint(validatedBy = VintagesOfEarlierYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface VintagesOfEarlierYears {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<VintagesOfEarlierYears, CorporateTaxRequest> {

        static final String MESSAGE =
                "must be keyed by the last day of an earlier taxation year: none after the day before this year starts";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String message, Violations violations) {
            var requestYear = request.findYear();
            var corporations = request.getCorporations();
            if (corporations == null || requestYear.isEmpty()) {
                return;
            }
            Year year = requestYear.get();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getOpening() == null) {
                    continue;
                }
                LocalDate lastDay = c.openingsLastDay(year);
                var opening = c.getOpening();
                earlier(opening.getNonCapitalLossesByYear(), lastDay, i, "nonCapitalLossesByYear", message, violations);
                earlier(opening.getDonations(), lastDay, i, "donations", message, violations);
            }
        }

        /** Whether each of {@code vintages}' keys is no later than {@code lastDay}; if not, says so on the map. */
        private static void earlier(
                @Nullable Map<LocalDate, ?> vintages,
                LocalDate lastDay,
                int corporation,
                String field,
                String message,
                Violations violations) {
            if (vintages == null || vintages.keySet().stream().noneMatch(arose -> arose.isAfter(lastDay))) {
                return;
            }
            violations.at(message, "corporations", corporation, "opening", field);
        }
    }
}
