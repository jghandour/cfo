package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.NetCapitalLosses;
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

/**
 * Each corporation's net capital loss balances (opening and carried back) are keyed by the last day of the taxation year
 * each loss was incurred in (Schedule 4, Part 6, "Year of origin"), of years a loss of the year may be applied from: not
 * the year itself, whose own loss the return works out (the opening's none after its last day, the day before this year
 * starts); no more than three after it (s. 111(1)(b)), counted by the calendar years they end in; and none from 1988 to 2000, whose inclusion rate was not one-half
 * (docs/model/README.md, Scope). Reported on the corporation's opening.netCapitalLosses or netCapitalLossesCarriedBack.
 */
@Documented
@Constraint(validatedBy = CorporateNetCapitalLossYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CorporateNetCapitalLossYears {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CorporateNetCapitalLossYears, CorporateTaxRequest> {

        static final String MESSAGE =
                "must give loss years other than the year, at most three after it, and none from 1988 to 2000 (an"
                        + " inclusion rate other than one-half)";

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
                if (c == null) {
                    continue;
                }
                LocalDate lastDay = c.openingsLastDay(year);
                if (c.getOpening() != null
                        && c.getOpening().getNetCapitalLosses() != null
                        && !c.getOpening().getNetCapitalLosses().keySet().stream()
                                .allMatch(lossYear -> !lossYear.isAfter(lastDay)
                                        && NetCapitalLosses.atOneHalf(Year.from(lossYear)))) {
                    violations.at(message, "corporations", i, "opening", "netCapitalLosses");
                }
                LocalDate end = c.taxYear(year).end();
                if (c.getNetCapitalLossesCarriedBack() != null
                        && !c.getNetCapitalLossesCarriedBack().keySet().stream()
                                .allMatch(lossYear -> (!lossYear.isAfter(lastDay) || lossYear.isAfter(end))
                                        && !Year.from(lossYear).isAfter(year.plusYears(CarryBackWindow.YEARS))
                                        && NetCapitalLosses.atOneHalf(Year.from(lossYear)))) {
                    violations.at(message, "corporations", i, "netCapitalLossesCarriedBack");
                }
            }
        }
    }
}
