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
import java.time.Year;

/**
 * Remuneration of an earlier year paid this year: its year is before the request's, and it's paid in the taxation year
 * (s. 78(4): deemed incurred in "the taxation year in which the amount is paid"). Reported on the year and on the day.
 */
@Documented
@Constraint(validatedBy = EarlierYearsRemunerationPaidInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EarlierYearsRemunerationPaidInTheYear {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EarlierYearsRemunerationPaidInTheYear, CorporateTaxRequest> {

        static final String MESSAGE = "must be an earlier year paid in the request's year";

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
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null || corporation.getEarlierYearsRemunerationPaid() == null) {
                    continue;
                }
                var taxYear = corporation.taxYear(requestYear.get());
                var paid = corporation.getEarlierYearsRemunerationPaid();
                for (int j = 0; j < paid.size(); j++) {
                    var part = paid.get(j);
                    if (part == null) {
                        continue;
                    }
                    var explicitYearEnd = part.findYearEnd();
                    if (explicitYearEnd.isPresent()) {
                        var end = explicitYearEnd.get();
                        if (!end.isBefore(taxYear.start())) {
                            violations.at(
                                    "must be before the corporation's tax year start",
                                    "corporations",
                                    i,
                                    "earlierYearsRemunerationPaid",
                                    j,
                                    "yearEnd");
                        }
                        if (part.getYear() != null && !Year.from(end).equals(part.getYear())) {
                            violations.at(
                                    "must fall in year",
                                    "corporations",
                                    i,
                                    "earlierYearsRemunerationPaid",
                                    j,
                                    "yearEnd");
                        }
                    } else if (part.getYear() != null && !part.getYear().isBefore(requestYear.get())) {
                        violations.at(message, "corporations", i, "earlierYearsRemunerationPaid", j, "year");
                    }
                    var day = part.getPaymentDate();
                    if (day != null && !taxYear.contains(day)) {
                        violations.at(message, "corporations", i, "earlierYearsRemunerationPaid", j, "paymentDate");
                    }
                }
            }
        }
    }
}
