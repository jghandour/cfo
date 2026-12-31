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
import java.time.YearMonth;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * A revocation (CPT30 Part D) is of an election to stop made in an earlier year (CPP Act s. 12(1.1)(e): not in the year
 * it's made), in the year or before it, at the ages an election is made at ({@link CppElectedAtAge}). Reported on
 * cppElectionRevoked.
 */
@Documented
@Constraint(validatedBy = CppRevokedAfterElection.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CppRevokedAfterElection {

    String message() default "must be in a year after cppElectedToStop's";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<CppRevokedAfterElection, PersonalTaxRequest> {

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
                var refused =
                        person.findCppElectionRevoked().flatMap(month -> refused(violations, year, person, month));
                if (refused.isPresent()) {
                    violations.at(refused.get(), "people", i, "cppElectionRevoked");
                }
            }
            return violations.none();
        }

        private Optional<String> refused(
                Violations violations, Year year, PersonalTaxRequest.Taxpayer person, YearMonth revoked) {
            var elected = person.findCppElectedToStop();
            if (elected.isEmpty()) {
                return Optional.of("must not be given without cppElectedToStop");
            }
            if (Year.from(revoked).isAfter(year)) {
                return Optional.of("must not be after the year");
            }
            if (revoked.getYear() <= elected.get().getYear()) {
                return Optional.of(violations.defaultMessage());
            }
            return CppElectedAtAge.Validator.outsideAges(tables, year, person, revoked)
                    ? Optional.of(CppElectedAtAge.AT_AGE)
                    : Optional.empty();
        }
    }
}
