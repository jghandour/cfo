package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.TrustTaxationYears;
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

/**
 * The trust's net capital loss balances are of taxation years of its own, each named by its last day, a loss of which
 * the year may apply: not the year itself, whose own loss the return works out, a year before it or one of the three
 * taxation years immediately following (s. 111(1)(b)), and none ending from 1988 to 2000, whose inclusion rate was not
 * one-half (docs/model/README.md, Scope). The first of two taxation years ending in the year's calendar year (s.
 * 249(4.1), s. 104(13.4)(a)) is a year before the second. Reported on netCapitalLosses.
 */
@Documented
@Constraint(validatedBy = EstateNetCapitalLossYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EstateNetCapitalLossYears {

    String message() default
            "must give loss years by the last day of a taxation year of the trust's, other than the year,"
                    + " at most three taxation years after it, and none ending from 1988 to 2000 (an inclusion rate other than"
                    + " one-half)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<EstateNetCapitalLossYears, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getNetCapitalLosses() == null) {
                return true;
            }
            var years = request.findTaxationYears(rules);
            if (years.isEmpty()
                    || request.getNetCapitalLosses().keySet().stream()
                            .allMatch(lossYear -> applicable(years.get(), lossYear))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "netCapitalLosses");
            return false;
        }

        private static boolean applicable(TrustTaxationYears years, LocalDate lossYear) {
            var after = years.yearsAfter(lossYear);
            return (years.yearsBefore(lossYear).isPresent()
                            || (after.isPresent() && after.getAsInt() <= CarryBackWindow.YEARS))
                    && NetCapitalLosses.atOneHalf(Year.from(lossYear));
        }
    }
}
