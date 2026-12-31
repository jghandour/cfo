package com.jagsits.financial.personal.benefit.cpp;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.payroll.ContributionTables;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * A contributing spouse's election to stop is made as the contributor's is ({@link ElectedWhilePayable},
 * {@link ElectedBetween65And70}): while their retirement pension is payable (CPP Act s. 12(1)(c)(i)), so not before
 * their firstPayment, and in a month form CPT30 takes it in ({@link ContributionTables#stopElectionMadeIn}). Reported on electedToStop.
 */
@Documented
@Constraint(validatedBy = ValidSpouseElection.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidSpouseElection {

    String message() default "must be from {earliest} to {latest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidSpouseElection, CppCalculator.ContributingSpouse> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.ContributingSpouse spouse, ConstraintValidatorContext context) {
            if (spouse == null || spouse.getBirthDate() == null || spouse.getFirstPayment() == null) {
                return true;
            }
            var elected = spouse.findElectedToStop().orElse(null);
            if (elected == null) {
                return true;
            }
            boolean selfEmployedOnly = spouse.getSource() instanceof CppEarningsRecord record
                    && record.getSelfEmployedEarnings() != null
                    && record.getSelfEmployedEarnings().containsKey(Year.from(elected))
                    && (record.getIncomeReceived() == null || !record.hasEmploymentIncomeIn(Year.from(elected)));
            var at65 = selfEmployedOnly
                    ? ContributionTables.firstSelfEmployedStopElectionMonth(spouse.getBirthDate(), rules.standardAge())
                    : ContributionTables.firstStopElectionMonth(spouse.getBirthDate(), rules.standardAge());
            var earliest = at65.isAfter(spouse.getFirstPayment()) ? at65 : spouse.getFirstPayment();
            var latest = selfEmployedOnly
                    ? ContributionTables.lastSelfEmployedStopElectionMonth(spouse.getBirthDate(), rules.latestAge())
                    : ContributionTables.lastStopElectionMonth(spouse.getBirthDate(), rules.latestAge());
            if (!elected.isBefore(earliest) && !elected.isAfter(latest)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .addMessageParameter("latest", latest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("electedToStop")
                    .addConstraintViolation();
            return false;
        }
    }
}
