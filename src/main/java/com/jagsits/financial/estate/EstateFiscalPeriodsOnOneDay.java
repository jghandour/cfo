package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TrustTaxationYears.FiscalPeriodsThenCalendarYears;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The fiscal periods the request names, as loss years and carryover years, end on one day of the year: an estate's
 * accounts are made up to one, "no change in the time when that period ends" made "without the concurrence of the
 * Minister" (s. 249(5)), which the request can't give. Where they end on more than one, the law doesn't say which is
 * wrong, so each of netCapitalLosses, nonCapitalLosses and minimumTaxCarriedForward naming one is reported. A year the
 * return's own rules out (its year a fiscal period too, on another day) is left to its own map's constraint.
 */
@Documented
@Constraint(validatedBy = EstateFiscalPeriodsOnOneDay.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EstateFiscalPeriodsOnOneDay {

    String message() default
            "must give fiscal periods ending on one day of the year, as the estate's do (ITA s. 249(5)): the loss years"
                    + " and carryover years given end on more than one";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<EstateFiscalPeriodsOnOneDay, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || !(request.findTaxationYears(rules).orElse(null) instanceof FiscalPeriodsThenCalendarYears years)
                    || FiscalPeriodsThenCalendarYears.endOnOneDayOfTheYear(
                            years.fiscalPeriodsAmong(request.yearsNamed()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            report(violations, context, years, request.getNetCapitalLosses(), "netCapitalLosses");
            report(violations, context, years, request.getNonCapitalLosses(), "nonCapitalLosses");
            report(violations, context, years, request.getMinimumTaxCarriedForward(), "minimumTaxCarriedForward");
            return false;
        }

        private static void report(
                Violations violations,
                ConstraintValidatorContext context,
                FiscalPeriodsThenCalendarYears years,
                @Nullable Map<LocalDate, Money> byYear,
                String field) {
            if (byYear != null
                    && !years.fiscalPeriodsAmong(byYear.keySet().stream()
                                    .filter(Objects::nonNull)
                                    .toList())
                            .isEmpty()) {
                violations.at(context.getDefaultConstraintMessageTemplate(), field);
            }
        }
    }
}
