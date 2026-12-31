package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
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
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * An election to stop contributing (CPT30, CPP Act s. 12(1)(c)(ii)) is made in the year or before it, in a month form
 * CPT30 takes it in ({@link ContributionTables#stopElectionMadeIn}: from the day after the 65th birthday to the day before the 70th, its
 * month read from the birthDate, or without one a month of a year the age reached is 65 to 70 in), as payroll's
 * cppElectedToStop; and while a retirement pension is payable ((c)(i)), so not before its first payment's month where
 * cppRetirementPensionFirstPayment gives it. Reported on cppElectedToStop.
 */
@Documented
@Constraint(validatedBy = CppElectedAtAge.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CppElectedAtAge {

    String AT_AGE = "must be from the month of the day after the 65th birthday to that of the day before the 70th";

    String message() default AT_AGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<CppElectedAtAge, PersonalTaxRequest> {

        private final ContributionTables tables;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPeople() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            Year year = request.getYear();
            var violations = new Violations(context);
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var person = people.get(i);
                if (person == null || person.findAge().isEmpty()) {
                    continue;
                }
                var refused = person.findCppElectedToStop().flatMap(month -> refused(year, person, month));
                if (refused.isPresent()) {
                    violations.at(refused.get(), "people", i, "cppElectedToStop");
                }
            }
            return violations.none();
        }

        private Optional<String> refused(Year year, PersonalTaxRequest.Taxpayer person, YearMonth made) {
            if (Year.from(made).isAfter(year)) {
                return Optional.of("must not be after the year");
            }
            if (person.findCppRetirementPensionFirstPayment()
                    .filter(made::isBefore)
                    .isPresent()) {
                return Optional.of("must not be before cppRetirementPensionFirstPayment");
            }
            return outsideAges(tables, year, person, made) ? Optional.of(AT_AGE) : Optional.empty();
        }

        /**
         * Whether {@code made} is outside the months its form takes an election or its revocation in: Schedule 8 (CPP
         * Act s. 13(1.2)) in a year with self-employment and no employment income, else CPT30 (s. 12(1.1)).
         */
        static boolean outsideAges(
                ContributionTables tables, Year year, PersonalTaxRequest.Taxpayer person, YearMonth made) {
            var ages = tables.cpp().forYear(year, InflationIndex.of(year, Rate.ZERO));
            boolean selfEmployedOnly = made.getYear() == year.getValue()
                    && !person.getEmploymentIncome().isPositive()
                    && !person.getBusinesses().isEmpty();
            var birth = person.getBirthDate();
            if (selfEmployedOnly && birth != null) {
                return made.isBefore(
                                ContributionTables.firstSelfEmployedStopElectionMonth(birth, ages.getStopElectionAge()))
                        || made.isAfter(ContributionTables.lastSelfEmployedStopElectionMonth(
                                birth, ages.getContributionEndAge()));
            }
            return !ContributionTables.stopElectionMadeIn(ages, made, year, person.getAge(), birth);
        }
    }
}
