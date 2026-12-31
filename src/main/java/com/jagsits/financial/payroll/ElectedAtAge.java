package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.InflationIndex;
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
import java.time.YearMonth;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * An election to stop contributing is made in a month form CPT30 takes it in ({@link ContributionTables#stopElectionMadeIn}: from the day
 * after the 65th birthday to the day before the 70th, its month read from the birth date, or without one any of the
 * year where the age reached in it is 65 to 70). Reported on cppElectedToStop. An election in effect (cppStopped) is
 * one made in an earlier year or month, in effect from the month after it's made (s. 12(1.1)(b)), so not on a pay
 * before the month after the first CPT30 takes (before February where only the age is given), nor on an undated one in
 * the year of the 65th birthday, whose election is cppElectedToStop's; it stays in effect until revoked (s.
 * 12(1.1)(c)), so past 70 too.
 */
@Documented
@Constraint(validatedBy = ElectedAtAge.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ElectedAtAge {

    String message() default
            "must be from the month of the day after the 65th birthday to that of the day before the 70th";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Created by Spring's constraint validator factory, which injects the contribution tables. */
    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ElectedAtAge, PayPeriodRequest> {

        private final ContributionTables tables;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.findYear().isEmpty()
                    || request.findAge().isEmpty()
                    || request.getInflationRate() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            var elected = request.findCppElectedToStop()
                    .flatMap(month -> electionRefused(request, month, context.getDefaultConstraintMessageTemplate()));
            if (elected.isPresent()) {
                valid = false;
                new Violations(context).at(elected.get(), "cppElectedToStop");
            }
            var revoked = request.findCppElectionRevoked().flatMap(month -> revocationRefused(request, month));
            if (revoked.isPresent()) {
                valid = false;
                new Violations(context).at(revoked.get(), "cppElectionRevoked");
            }
            var stopped = request.isCppStopped() ? stoppedRefused(request) : Optional.<String>empty();
            if (stopped.isPresent()) {
                valid = false;
                new Violations(context).at(stopped.get(), "cppStopped");
            }
            return valid;
        }

        private Optional<String> electionRefused(PayPeriodRequest request, YearMonth made, String atAgeMessage) {
            if (!Year.from(made).equals(request.getYear())) {
                return Optional.of("must be in the pay's year");
            }
            return atAge(request, made) ? Optional.empty() : Optional.of(atAgeMessage);
        }

        /**
         * A revocation (CPT30 Part D) is of an election made in an earlier year (s. 12(1.1)(e), (f)): so not beside
         * cppElectedToStop, in a year after the first month CPT30 takes an election in (without a birth date, at 66 or
         * more), no later than the month of the day before the 70th birthday (without a birth date, the pensionable
         * months' last in the year of 70), and not after the month of the death
         * (the form is the employee's to sign).
         */
        private Optional<String> revocationRefused(PayPeriodRequest request, YearMonth revoked) {
            Year year = request.getYear();
            if (!Year.from(revoked).equals(year)) {
                return Optional.of("must be in the pay's year");
            }
            if (request.findCppElectedToStop().isPresent()) {
                return Optional.of(
                        "must not be given with cppElectedToStop: an election isn't made and revoked in one year");
            }
            var ages = cpp(request);
            boolean afterAYearOfElection = request.findBirthDate()
                    .map(birth -> year.isAfter(
                            Year.from(ContributionTables.firstStopElectionMonth(birth, ages.getStopElectionAge()))))
                    .orElse(request.getAge() > ages.getStopElectionAge());
            if (!afterAYearOfElection
                    || !ContributionTables.stopElectionMadeIn(
                            ages,
                            revoked,
                            year,
                            request.getAge(),
                            request.findBirthDate().orElse(null))
                    || afterThe70thBirthdaysMonth(request, ages, revoked)) {
                return Optional.of(
                        "must be in a year after an election to stop can first be made, and before the 70th birthday");
            }
            return request.findDateOfDeath()
                    .filter(death -> revoked.isAfter(YearMonth.from(death)))
                    .map(death -> "must not be after the month of the death");
        }

        /**
         * Without a birth date, in the year of the 70th birthday the pensionable months (without a death) run to its
         * month, so a later revocation is past CPT30's last day.
         */
        private static boolean afterThe70thBirthdaysMonth(
                PayPeriodRequest request, ContributionTables.Cpp ages, YearMonth revoked) {
            return request.findBirthDate().isEmpty()
                    && request.findDateOfDeath().isEmpty()
                    && request.getAge() == ages.getContributionEndAge()
                    && request.findPensionableMonths()
                            .filter(months -> revoked.getMonthValue() > months)
                            .isPresent();
        }

        private Optional<String> stoppedRefused(PayPeriodRequest request) {
            if (request.findCppElectionRevoked().isPresent()) {
                return Optional.of("must not be true with cppElectionRevoked: the revocation gives the months the"
                        + " election was in effect");
            }
            int electionAge = cpp(request).getStopElectionAge();
            if (request.getAge() < electionAge) {
                return Optional.of("must not be true before the year of the 65th birthday");
            }
            var payDate = request.findPayDate();
            if (payDate.isEmpty()) {
                return request.getAge() == electionAge
                        ? Optional.of("must not be true on an undated pay in the year of the 65th birthday: an election"
                                + " made in it is cppElectedToStop")
                        : Optional.empty();
            }
            return payDate.get().isBefore(firstInEffect(request, electionAge))
                    ? Optional.of("must not be true on a pay dated before an election made after the 65th birthday"
                            + " has effect")
                    : Optional.empty();
        }

        /**
         * The first day an election can have effect: the first of the month after the first CPT30 takes one in, or
         * February 1 of the year of the 65th birthday where only the age is given (none of a later year's is shown).
         */
        private static LocalDate firstInEffect(PayPeriodRequest request, int electionAge) {
            YearMonth first = request.findBirthDate()
                    .map(birth -> ContributionTables.firstStopElectionMonth(birth, electionAge))
                    .orElse(request.getYear()
                            .minusYears(request.getAge() - electionAge)
                            .atMonth(1));
            return first.plusMonths(1).atDay(1);
        }

        private ContributionTables.Cpp cpp(PayPeriodRequest request) {
            Year year = request.getYear();
            return tables.cpp().forYear(year, InflationIndex.of(year, request.getInflationRate()));
        }

        private boolean atAge(PayPeriodRequest request, YearMonth month) {
            Year year = request.getYear();
            return ContributionTables.stopElectionMadeIn(
                    cpp(request),
                    month,
                    year,
                    request.getAge(),
                    request.findBirthDate().orElse(null));
        }
    }
}
