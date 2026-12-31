package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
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
 * A graduated rate estate has a date of death (its 36 months run from it, ITA s. 248(1)), on or before the tax year's
 * end (reported on dateOfDeath). The tax year ends in the year, and on December 31 but for a graduated rate estate's
 * within its 36 months (s. 249(1), (4.1): a trust's year is the calendar year, a graduated rate estate's the period its
 * accounts are made up for, ending at the latest when it ceases to be one; reported on taxYearEnd), or an alter ego or
 * joint trust's that includes its lifetime beneficiary's death, which ends at the end of that day (s. 104(13.4)(a)).
 */
@Documented
@Constraint(validatedBy = DiesBeforeTheYearEnds.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DiesBeforeTheYearEnds {

    String message() default "must be on or before the tax year's end";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<DiesBeforeTheYearEnds, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var year = request.findYear();
            var end = request.findTaxYearEnd();
            if (end.isPresent() && year.isPresent() && !Year.from(end.get()).equals(year.get())) {
                return violation(context, "taxYearEnd", "must be in the year");
            }
            if (end.isPresent() && endsAtLifetimeBeneficiaryDeath(request, end.get())) {
                return true;
            }
            var death = request.findDateOfDeath();
            boolean graduated = request.getTrustType() == TrustType.GRADUATED_RATE_ESTATE;
            if (death.isEmpty()) {
                return (!graduated || violation(context, "dateOfDeath", "must not be null for a graduated rate estate"))
                        && (end.isEmpty()
                                || isDecember31(end.get())
                                || violation(context, "taxYearEnd", notDecember31()));
            }
            if (year.isEmpty()) {
                return true;
            }
            LocalDate yearEnd = end.orElseGet(() -> year.get().atDay(year.get().length()));
            if (death.get().isAfter(yearEnd)) {
                return violation(context, "dateOfDeath", context.getDefaultConstraintMessageTemplate());
            }
            boolean within36Months = !yearEnd.isAfter(rules.lastDayAsGraduatedRateEstate(death.get()));
            return (graduated && within36Months)
                    || isDecember31(yearEnd)
                    || violation(context, "taxYearEnd", notDecember31());
        }

        private static boolean endsAtLifetimeBeneficiaryDeath(EstateIncomeTaxRequest request, LocalDate end) {
            return request.getTrustType() != null
                    && request.getTrustType().isLifetimeBenefit()
                    && request.findDateOfDeath().isEmpty()
                    && request.findLifetimeBeneficiaryDateOfDeath()
                            .filter(end::equals)
                            .isPresent();
        }

        /** The calendar year's last day. */
        private static boolean isDecember31(LocalDate day) {
            Year year = Year.from(day);
            return day.equals(year.atDay(year.length()));
        }

        private static String notDecember31() {
            return "must be December 31 but for a graduated rate estate's within its 36 months or the year of an alter"
                    + " ego or joint trust's lifetime beneficiary's death";
        }

        private static boolean violation(ConstraintValidatorContext context, String field, String message) {
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, field);
            return false;
        }
    }
}
