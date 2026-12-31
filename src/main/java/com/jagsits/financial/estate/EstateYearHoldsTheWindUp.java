package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;

/**
 * An estate's taxation year with the wind-ups ends within its first three (SharesAtDeathRequest.estateTaxationYearsOf), after its
 * deceased's death, and in the wind-up's year or the next: a year of at most twelve months (s. 249(5)) holding a day
 * of the wind-up's year. And it holds the closing of each corporation the deceased's holdings are in (its year's end in
 * the wind-up's year): it ends on or after it, and less than twelve months after it, as a year of at most twelve
 * months ending later began after it. Reported on the estate's taxYearEnd. Left out, the twelve months from the death
 * holding the last closing (SharesAtDeathRequest.closingsYearEndOf) are within the estate's first three taxation years
 * and hold every closing: reported on windUpYear.
 */
@Documented
@Constraint(validatedBy = EstateYearHoldsTheWindUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EstateYearHoldsTheWindUp {

    String message() default
            "must end in the wind-up's year or the next, within the estate's first three taxation years from the death";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EstateYearHoldsTheWindUp, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findYear().isEmpty() || !request.givesWhatItsReadingsRead()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Year windUp = request.getWindUpYear();
            for (int i = 0; i < request.getEstates().size(); i++) {
                var estate = request.getEstates().get(i);
                if (estate.findTaxYearEnd().isEmpty()) {
                    continue;
                }
                LocalDate end = estate.findTaxYearEnd().get();
                Year endYear = Year.from(end);
                boolean holds = !endYear.isBefore(windUp)
                        && !endYear.isAfter(windUp.plusYears(1))
                        && request.estateTaxationYearsOf(estate.getDeceasedId())
                                .map(years -> !end.isBefore(years.death()) && !end.isAfter(years.thirdEnds()))
                                .orElse(true);
                if (!holds) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "estates", i, "taxYearEnd");
                } else {
                    var closing = closingOutside(request, estate.getDeceasedId(), end);
                    if (closing.isPresent()) {
                        violations
                                .parameter("closing", closing.get())
                                .at(
                                        "must end on or after the closing of each corporation the deceased's"
                                                + " shares are in, and less than twelve months after it (s. 249(5)):"
                                                + " one closes {closing}",
                                        "estates",
                                        i,
                                        "taxYearEnd");
                    }
                }
            }
            reportDefaultYearOutside(request, violations);
            return violations.none();
        }

        /**
         * The first closing day of a corporation {@code deceased}'s holdings are in that the estate's year ending on
         * {@code end} can't hold: after it, before the death (the first of the estate's taxation years begins at the
         * death, s. 249(1)(b), so no year of the estate holds a day before it), or in an earlier of the estate's
         * taxation years (one beginning the day after the last ended, so not always a year before its end: twelve
         * months from a death on March 1 end on February 29 in a leap year, and the next begins on March 1); with no
         * day of death, on or before the same day a year earlier.
         */
        private static Optional<LocalDate> closingOutside(
                SharesAtDeathRequest request, PersonId deceased, LocalDate end) {
            var years = request.estateTaxationYearsOf(deceased);
            return request.closingsOf(deceased).stream()
                    .filter(closing -> closing.isAfter(end)
                            || years.map(y -> closing.isBefore(y.death())
                                            || !y.holding(closing).equals(end))
                                    .orElse(!closing.isAfter(end.minusYears(1))))
                    .findFirst();
        }

        /**
         * Where an estate's taxYearEnd is left out, the twelve months from the death holding its deceased's last
         * closing (SharesAtDeathRequest.closingsYearEndOf) are within its first three taxation years and hold every
         * closing: what's wrong with the first that isn't, reported on windUpYear.
         */
        private static void reportDefaultYearOutside(SharesAtDeathRequest request, Violations violations) {
            var deceased = request.getHoldings().stream()
                    .map(SharesAtDeathCalculator.Holding::getHolderId)
                    .distinct()
                    .toList();
            for (var person : deceased) {
                boolean given = request.getEstates().stream()
                        .anyMatch(e -> person.equals(e.getDeceasedId())
                                && e.findTaxYearEnd().isPresent());
                var years = request.estateTaxationYearsOf(person);
                var end = request.closingsYearEndOf(person);
                // A wind-up's year past the third's is WindsUpInTheFirstThreeYears' to refuse.
                if (given
                        || years.isEmpty()
                        || end.isEmpty()
                        || request.getWindUpYear().isAfter(Year.from(years.get().thirdEnds()))) {
                    continue;
                }
                if (end.get().isAfter(years.get().thirdEnds())) {
                    violations
                            .parameter("thirdEnds", years.get().thirdEnds())
                            .at(
                                    "must be within the estate's first three taxation years, the third ending"
                                            + " {thirdEnds}: a corporation closes after it",
                                    "windUpYear");
                    return;
                }
                var outside = closingOutside(request, person, end.get());
                if (outside.isPresent()) {
                    violations
                            .parameter("closing", outside.get())
                            .at(
                                    "must have the deceased's corporations close within one of the estate's"
                                            + " taxation years of twelve months from the death, or the estate's"
                                            + " taxYearEnd given: one closes {closing}",
                                    "windUpYear");
                    return;
                }
            }
        }
    }
}
