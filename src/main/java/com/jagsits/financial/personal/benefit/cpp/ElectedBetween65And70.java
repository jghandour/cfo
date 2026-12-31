package com.jagsits.financial.personal.benefit.cpp;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.payroll.ContributionTables;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * An election to stop contributing is made in a month form CPT30 takes it in ({@link ContributionTables#stopElectionMadeIn}: from the day
 * after the 65th birthday to the day before the 70th). Reported on starts.electedToStop.
 */
@Documented
@Constraint(validatedBy = ElectedBetween65And70.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ElectedBetween65And70 {

    String message() default "must be from {earliest} to {latest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ElectedBetween65And70, CppEstimateRequest> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getBirthDate() == null) {
                return true;
            }
            YearMonth elected = request.getStarts() == null
                    ? null
                    : request.getStarts().findElectedToStop().orElse(null);
            boolean selfEmployedOnly = elected != null
                    && request.getSource() instanceof CppEarningsRecord record
                    && record.getSelfEmployedEarnings() != null
                    && hasPositiveSelfEmployedEarnings(record, Year.from(elected))
                    && (record.getIncomeReceived() == null || !record.hasEmploymentIncomeIn(Year.from(elected)));
            var earliest = selfEmployedOnly
                    ? ContributionTables.firstSelfEmployedStopElectionMonth(request.getBirthDate(), rules.standardAge())
                    : ContributionTables.firstStopElectionMonth(request.getBirthDate(), rules.standardAge());
            var latest = selfEmployedOnly
                    ? ContributionTables.lastSelfEmployedStopElectionMonth(request.getBirthDate(), rules.latestAge())
                    : ContributionTables.lastStopElectionMonth(request.getBirthDate(), rules.latestAge());
            if (elected == null || (!elected.isBefore(earliest) && !elected.isAfter(latest))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .addMessageParameter("latest", latest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("starts")
                    .addPropertyNode("electedToStop")
                    .addConstraintViolation();
            return false;
        }

        private static boolean hasPositiveSelfEmployedEarnings(CppEarningsRecord record, Year year) {
            Money earnings = record.getSelfEmployedEarnings().get(year);
            return earnings != null && earnings.isPositive();
        }
    }
}
