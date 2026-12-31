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
 * A corporation's taxation year ends in the request's year, starts on or before its end (a year of one day, a
 * corporation wound up and dissolved the day its year began) and is no longer than a fiscal period can be, 53 weeks
 * (ITA s. 249.1(1)(a)). Reported on the end, or on the start where it is the one out. Its opening's years before it are
 * taxation years too ({@link Opening#checkYearsBefore}).
 */
@Documented
@Constraint(validatedBy = TaxYearEndsInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface TaxYearEndsInTheYear {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TaxYearEndsInTheYear, CorporateTaxRequest> {

        static final String MESSAGE = "must be in the request's year";
        private static final String BEFORE_THE_END = "must be on or before the tax year's end";
        private static final String NO_LONGER = "must be within 53 weeks of the tax year's end (ITA s. 249.1(1)(a))";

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
        static void check(CorporateTaxRequest request, String defaultMessage, Violations violations) {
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
                var end = corporation.findTaxYearEnd();
                if (end.isPresent() && end.get().getYear() != year.get().getValue()) {
                    violations.at(defaultMessage, "corporations", i, "taxYearEnd");
                    continue;
                }
                var opening = corporation.getOpening();
                if (opening != null) {
                    int index = i;
                    opening.checkYearsBefore(
                            corporation.taxYear(year.get()).start(),
                            (message, path) ->
                                    violations.at(message, "corporations", index, "opening." + String.join(".", path)));
                }
                var start = corporation.findTaxYearStart();
                if (start.isEmpty()) {
                    continue;
                }
                var taxYear = corporation.taxYear(year.get());
                if (start.get().isAfter(taxYear.end())) {
                    violations.at(BEFORE_THE_END, "corporations", i, "taxYearStart");
                } else if (taxYear.isLongerThanAFiscalPeriod()) {
                    violations.at(NO_LONGER, "corporations", i, "taxYearStart");
                }
            }
        }
    }
}
