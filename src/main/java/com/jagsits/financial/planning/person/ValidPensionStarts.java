package com.jagsits.financial.planning.person;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * An age or a date starts a pension within the ages it can start at (the month after the earliest age's birthday to
 * the month after the latest's). A retirement outside them is held to them when the plan runs.
 */
@Documented
@Constraint(validatedBy = ValidPensionStarts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidPensionStarts {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidPensionStarts, Taxpayer> {

        private final PensionRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Taxpayer person, ConstraintValidatorContext context) {
            if (person == null) {
                return true;
            }
            var violations = new Violations(context);
            person.findCpp()
                    .flatMap(CppPension::findStarts)
                    .ifPresent(starts ->
                            check(person, starts, rules.cppEarliestAge(), rules.cppLatestAge(), "cpp", violations));
            person.findOas()
                    .flatMap(OasPension::findStarts)
                    .ifPresent(starts ->
                            check(person, starts, rules.oasEarliestAge(), rules.oasLatestAge(), "oas", violations));
            return violations.none();
        }

        private static void check(
                Taxpayer person, PlanDate starts, int earliest, int latest, String pension, Violations violations) {
            String problem = problem(person, starts, earliest, latest);
            if (problem == null) {
                return;
            }
            String field = switch (starts) {
                case PlanDate.Age _ -> "age";
                case PlanDate.Date _ -> "date";
                default -> "_type";
            };
            violations
                    .parameter("earliest", earliest)
                    .parameter("latest", latest)
                    .at(problem, pension, "starts", field);
        }

        @SuppressWarnings("ConstantValue")
        private static @Nullable String problem(Taxpayer person, PlanDate starts, int earliest, int latest) {
            String range = "must start from {earliest} to {latest}";
            return switch (starts) {
                case PlanDate.YearAfter after ->
                    after.getEvent() == null ? null : problem(person, after.getEvent(), earliest, latest);
                case PlanDate.Retirement _ -> null;
                case PlanDate.Age age
                when age.getPersonId() != null && !age.getPersonId().equals(person.getId()) ->
                    "must be the person's own age";
                case PlanDate.Age age ->
                    age.getAge() == null || (age.getAge() >= earliest && age.getAge() <= latest) ? null : range;
                case PlanDate.Date date ->
                    date.getDate() == null
                                    || person.getBirthDate() == null
                                    || within(person.getBirthDate(), date.getDate(), earliest, latest)
                            ? null
                            : range;
                default -> "is not allowed here: a date, an age, a retirement, or the January after one";
            };
        }

        private static boolean within(LocalDate birth, LocalDate day, int earliest, int latest) {
            YearMonth first = YearMonth.from(day).plusMonths(1);
            return !first.isBefore(YearMonth.from(birth.plusYears(earliest)).plusMonths(1))
                    && !first.isAfter(YearMonth.from(birth.plusYears(latest)).plusMonths(1));
        }
    }
}
