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

/**
 * A corporation's second or later taxation year ending in the request's calendar year (its last year, the opening's,
 * ended in it: the year starts after January 1 of it) says what its last year can't: its taxation years that ended in
 * the preceding calendar year, which its business limit's reductions read ({@code opening.precedingCalendarYear}, ITA
 * s. 125(5.1)), required then and refused otherwise. Only such a year, associated with another corporation, gives the
 * business limit of its first one ending in the calendar year ({@code firstYearBusinessLimit}, s. 125(5)(a)).
 */
@Documented
@Constraint(validatedBy = LaterYearInTheCalendarYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface LaterYearInTheCalendarYear {

    String message() default Validator.REQUIRED;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<LaterYearInTheCalendarYear, CorporateTaxRequest> {

        static final String REQUIRED = "is required where the last taxation year ended in the request's year"
                + " (the tax year starts after its January 1): the taxation years that ended in the calendar year"
                + " before, which the business limit's reductions read (ITA s. 125(5.1))";
        private static final String ONLY_LATER = "must be left out unless the last taxation year ended in the request's"
                + " year (an opening, and a tax year starting after its January 1)";
        private static final String ONLY_ASSOCIATED = "must be left out for a corporation associated with no other in"
                + " the year (ITA s. 125(5)(a) reads its years associated with another corporation)";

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
            check(request, violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, Violations violations) {
            var year = request.findYear();
            var corporations = request.getCorporations();
            if (corporations == null || year.isEmpty()) {
                return;
            }
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null) {
                    continue;
                }
                boolean later = corporation.lastYearEndedIn(year.get());
                boolean given = corporation.hasPrecedingYear()
                        && corporation.getOpening().findPrecedingCalendarYear().isPresent();
                if (later && !given) {
                    violations.at(REQUIRED, "corporations", i, "opening.precedingCalendarYear");
                } else if (!later && given) {
                    violations.at(ONLY_LATER, "corporations", i, "opening.precedingCalendarYear");
                }
                var first = corporation.findFirstYearBusinessLimit();
                if (first.isPresent()) {
                    if (!later) {
                        violations.at(ONLY_LATER, "corporations", i, "firstYearBusinessLimit");
                    } else if (corporation.getAssociatedGroup() == null) {
                        violations.at(ONLY_ASSOCIATED, "corporations", i, "firstYearBusinessLimit");
                    }
                }
            }
        }
    }
}
