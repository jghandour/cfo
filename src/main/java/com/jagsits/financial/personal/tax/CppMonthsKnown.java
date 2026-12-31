package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
import lombok.RequiredArgsConstructor;

/**
 * In a year CPP covers only some months of (the 18th or 70th birthday's, a death's, one with months a disability
 * excludes or an election to stop made or revoked in it), a person with employment income and no payDeductions gives what CPP
 * counts: the pay received in the months it covers (pensionableEarnings), and those months (pensionableMonths) or a
 * birthDate to find them by (CPP Act ss. 12(1), 17, 19). In the year a retirement pension becomes payable, the
 * birthDate: s. 19(d)(i)(B) reads the months after 70. Reported on the person's field.
 */
@Documented
@Constraint(validatedBy = CppMonthsKnown.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CppMonthsKnown {

    String message() default
            "must not be null in a year CPP covers only some months of (the 18th or 70th birthday's, a death's,"
                    + " disabledMonths', cppElectedToStop's, cppElectionRevoked's)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<CppMonthsKnown, PersonalTaxRequest> {

        private final ContributionTables tables;

        /**
         * Whether CPP covers only some of the year's months for the person: a death in it, an age CPP starts or ends at
         * ({@code coversPartAtAge}, from the year's CPP table), months a disability excludes (s. 12(1)(b)), or an
         * election to stop made or revoked in it (s. 12(1)(c), (1.1)(b), (c)).
         */
        static boolean partYear(PersonalTaxRequest.Taxpayer person, Year year, boolean coversPartAtAge) {
            return person.findDateOfDeath().isPresent()
                    || coversPartAtAge
                    || !person.getDisabledMonths().isEmpty()
                    || person.findCppElectedToStop()
                            .filter(month -> Year.from(month).equals(year))
                            .isPresent()
                    || person.findCppElectionRevoked()
                            .filter(month -> Year.from(month).equals(year))
                            .isPresent();
        }

        /**
         * An election to stop made before the year and not revoked, in effect all of it (s. 12(1)(c), (1.1)(b), (c)): no
         * CPP. A revocation is validated no later than the year ({@link CppRevokedAfterElection}).
         */
        static boolean stoppedBefore(PersonalTaxRequest.Taxpayer person, Year year) {
            return person.findCppElectionRevoked().isEmpty()
                    && person.findCppElectedToStop()
                            .filter(month -> Year.from(month).isBefore(year))
                            .isPresent();
        }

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
                if (person == null
                        || person.findAge().isEmpty()
                        || person.getEmploymentIncome() == null
                        || person.getDisabledMonths() == null
                        || !person.getEmploymentIncome().isPositive()
                        || person.findPayDeductions().isPresent()) {
                    continue;
                }
                if (person.getBirthDate() == null
                        && person.findCppRetirementPensionFirstPayment()
                                .filter(month -> Year.from(month).equals(year))
                                .isPresent()) {
                    report(violations, i, "birthDate");
                }
                if (stoppedBefore(person, year)
                        || !partYear(person, year, tables.coversPartOfYearAt(year, person.getAge()))) {
                    continue;
                }
                boolean hasT4Slips =
                        person.getT4Slips() != null && !person.getT4Slips().isEmpty();
                if (!hasT4Slips && person.getPensionableEarnings() == null) {
                    report(violations, i, "pensionableEarnings");
                }
                if (person.findPensionableMonths().isEmpty() && person.getBirthDate() == null) {
                    report(violations, i, "pensionableMonths");
                }
            }
            return violations.none();
        }

        private static void report(Violations violations, int index, String field) {
            violations.at(
                    switch (field) {
                        case "pensionableMonths" ->
                            "must not be null without a birthDate in a year CPP covers only some months of"
                                    + " (the 18th or 70th birthday's, a death's, disabledMonths',"
                                    + " cppElectedToStop's, cppElectionRevoked's)";
                        case "birthDate" -> "must not be null in the year of cppRetirementPensionFirstPayment";
                        default -> violations.defaultMessage();
                    },
                    "people",
                    index,
                    field);
        }
    }
}
