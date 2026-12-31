package com.jagsits.financial.hst;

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
import lombok.RequiredArgsConstructor;

/**
 * Threshold periods an election was tested on need one in effect at the year's start. The quick method's election
 * and its revocation take effect on the first day of a reporting period (ETA s. 227(2)(b),
 * (4.1)(a); Streamlined Accounting (GST/HST) Regulations s. 16(1)): an election in the year on the first day of one of
 * its reporting periods, a revocation too, a year at least after the election and dated within the fiscal year (so with
 * one given). Each reported on its day.
 */
@Documented
@Constraint(validatedBy = QuickElectionDays.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface QuickElectionDays {

    String message() default "must be the first day of one of the fiscal year's reporting periods";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<QuickElectionDays, HstRequest> {

        private final HstRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var election = request.findQuickElectionDay();
            var revocation = request.findQuickRevocationDay();
            if (!request.getElectionThresholdPeriods().isEmpty() && !request.isQuickMethodElected()) {
                return report(context, "needs an election in effect at the year's start", "electionThresholdPeriods");
            }
            if (revocation.isPresent() && (request.findFiscalCalendar().isEmpty() || election.isEmpty())) {
                return report(context, "needs the election's day and the fiscal year's start", "quickRevocationDay");
            }
            boolean inYear = request.isQuickElectionInTheFiscalYear();
            if ((!inYear && revocation.isEmpty()) || !periodsKnown(request)) {
                return true;
            }
            var starts = rules.reportingPeriodStarts(request);
            boolean valid = true;
            if (inYear && !starts.contains(election.orElseThrow())) {
                valid = report(context, context.getDefaultConstraintMessageTemplate(), "quickElectionDay");
            }
            if (revocation.isEmpty()) {
                return valid;
            }
            if (!starts.contains(revocation.get())) {
                valid = report(context, context.getDefaultConstraintMessageTemplate(), "quickRevocationDay");
            } else if (revocation.get().isBefore(election.get().plusYears(1))) {
                valid = report(context, "must be at least a year after the election took effect", "quickRevocationDay");
            }
            return valid;
        }

        /**
         * The facts the reporting periods are worked from are there (validation reports the ones that aren't): this
         * validator runs before the others.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean periodsKnown(HstRequest request) {
            return request.getSales() != null
                    && request.getBasicGrocerySales() != null
                    && request.getCapitalRealPropertySales() != null
                    && request.getRealPropertySales() != null
                    && request.getAssociatedSupplies() != null
                    && request.getMonths() != null
                    && request.getMonths().stream()
                            .allMatch(m -> m != null
                                    && m.getSales() != null
                                    && m.getBasicGrocerySales() != null
                                    && m.getCapitalRealPropertySales() != null)
                    && request.givesWholeFiscalYearOfMonths();
        }

        private static boolean report(ConstraintValidatorContext context, String message, String field) {
            new Violations(context).at(message, field);
            return false;
        }
    }
}
