package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.CppPension;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Post-retirement benefits in pay at the start only with a retirement pension first paid in an earlier year: CPP Act s.
 * 76.1 pays one "to a beneficiary of a retirement pension", from the January after the year of the earnings that
 * earned it, which come after the pension starts. The pension's first month is the projection's (PensionStarts), its
 * start read against the people's births and retirements (none: the standard age); a start the request can't date yet
 * (an unknown person's retirement) isn't judged.
 */
@Documented
@Constraint(validatedBy = PostRetirementBenefitsInPay.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface PostRetirementBenefitsInPay {

    String message() default "must be zero unless the CPP pension started in a year before the plan's start";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<PostRetirementBenefitsInPay, ProjectionRequest> {

        private final CppRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (!request.getPeople().stream().allMatch(Objects::nonNull)
                    || request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var taxpayers = request.getTaxpayers();
            YearMonth start = YearMonth.from(request.getStartDate());
            for (int i = 0; i < request.getPeople().size(); i++) {
                var person = request.getPeople().get(i);
                var taxpayer = Person.findTaxpayer(person);
                if (taxpayer.isEmpty() || taxpayer.get().getBirthDate() == null) {
                    continue;
                }
                var cpp = taxpayer.get().findCpp();
                if (cpp.isEmpty()
                        || cpp.get().getPostRetirementBenefitsInPay() == null
                        || !cpp.get().getPostRetirementBenefitsInPay().isPositive()) {
                    continue;
                }
                // s. 76.1: paid from the January after the year earning it, earned once the pension is paid.
                var first = firstMonth(taxpayer.get(), cpp.get(), taxpayers, request);
                if (first != null && first.getYear() >= start.getYear()) {
                    violations.at(violations.defaultMessage(), "people", i, "cpp", "postRetirementBenefitsInPay");
                }
            }
            return violations.none();
        }

        private @Nullable YearMonth firstMonth(
                Taxpayer person, CppPension cpp, List<Taxpayer> taxpayers, ProjectionRequest request) {
            var starts = cpp.findStarts();
            if (starts.isPresent() && !datable(starts.get(), taxpayers)) {
                return null;
            }
            LocalDate birth = person.getBirthDate();
            return starts.map(s -> s.firstPensionMonth(
                            request.getPeopleCalendar(),
                            age -> rules.firstPaymentAt(birth, age),
                            rules.earliestAge(),
                            rules.latestAge(),
                            rules.standardAge()))
                    .orElse(rules.firstPaymentAt(birth, rules.standardAge()));
        }

        /**
         * Whether the request has what the start's day reads: its date, or the person's birth or retirement it follows.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean datable(PlanDate starts, List<Taxpayer> taxpayers) {
            return switch (starts) {
                case PlanDate.Date date -> date.getDate() != null;
                case PlanDate.Age age ->
                    age.getAge() != null
                            && taxpayers.stream()
                                    .anyMatch(t -> t.getId() != null
                                            && t.getId().equals(age.getPersonId())
                                            && t.getBirthDate() != null);
                case PlanDate.Retirement retirement ->
                    taxpayers.stream()
                            .anyMatch(t -> t.getId() != null
                                    && t.getId().equals(retirement.getPersonId())
                                    && t.getRetirementDate() != null);
                case PlanDate.YearAfter after -> after.getEvent() != null && datable(after.getEvent(), taxpayers);
                // A pension start can't be any of these (ValidPensionStarts): nothing to judge.
                case PlanDate.YoungestDependantAge _,
                        PlanDate.PensionStart _,
                        PlanDate.Death _,
                        PlanDate.FirstDeath _,
                        PlanDate.LastDeath _,
                        PlanDate.Conversion _,
                        PlanDate.Closing _,
                        PlanDate.Sale _ -> false;
            };
        }
    }
}
