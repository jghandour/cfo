package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;
import static org.apache.commons.lang3.ObjectUtils.allNotNull;

import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.budget.BudgetItem;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Dependant;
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
import java.time.Year;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Dates line up with startDate: everyone is born by startDate and still alive in its year,
 * expenses and transfers start no later than the last year anyone is alive, and SINGLE ones fall inside the projection.
 */
@Documented
@Constraint(validatedBy = FitsTimeline.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface FitsTimeline {

    String message() default "is outside the projection timeline";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<FitsTimeline, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()
                    || isEmpty(request.getPeople())
                    || !request.getPeople().stream().allMatch(Validator::isComplete)
                    || request.getTaxpayers().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var startDate = request.getStartDate();
            var startYear = Year.from(startDate);
            var planLastYear = request.getLastYear();
            var people = request.getPeople();

            for (int i = 0; i < people.size(); i++) {
                switch (people.get(i)) {
                    case Taxpayer person -> {
                        if (person.getBirthDate().isAfter(startDate)) {
                            violations.at("is after startDate", "people", i, "birthDate");
                        }
                        if (person.lastYear().isBefore(startYear)) {
                            violations.at("is below the person's age in startYear", "people", i, "lifeExpectancy");
                        }
                    }
                    case Dependant dependant -> {
                        if (dependant.getType() == Dependant.Type.PARENT_OR_GRANDPARENT
                                && dependant.ageIn(startYear) < 18) {
                            violations.at(
                                    "must be at least 18 in the plan's start year for a parent or grandparent",
                                    "people",
                                    i,
                                    "birthDate");
                        }
                        var validLifeExpectancy = dependant
                                .findLifeExpectancy()
                                .filter(le -> le <= 120)
                                .flatMap(_ -> dependant.findLastYear());
                        if (validLifeExpectancy
                                .filter(ly -> ly.isBefore(startYear))
                                .isPresent()) {
                            violations.at("is below the person's age in startYear", "people", i, "lifeExpectancy");
                        } else if (dependant.findLifeExpectancy().isEmpty() && dependant.ageIn(planLastYear) > 120) {
                            violations.at(
                                    "must be set so the dependant's age does not exceed 120",
                                    "people",
                                    i,
                                    "lifeExpectancy");
                        }
                    }
                }
            }

            var budget = request.getBudget();
            if (budget != null) {
                var last = Years.lastDay(request.getLastYear());
                checkDates(violations, budget.getExpenses(), "expenses", startDate, last);
                checkDates(violations, budget.getTransfers(), "transfers", startDate, last);
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void checkDates(
                Violations violations,
                List<? extends BudgetItem> items,
                String list,
                LocalDate startDate,
                LocalDate last) {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                boolean single =
                        item.getFrequency() != null && !item.getFrequency().isRecurring();
                if (item.findStarts()
                        .flatMap(PlanDate::findDate)
                        .filter(date -> date.isAfter(last) || (single && date.isBefore(startDate)))
                        .isPresent()) {
                    if (single) {
                        violations
                                .parameter("startDate", startDate)
                                .parameter("last", last)
                                .at("must be between {startDate} and {last}", "budget", list, i, "starts", "date");
                    } else {
                        violations
                                .parameter("last", last)
                                .at("must be on or before {last}", "budget", list, i, "starts", "date");
                    }
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private static boolean isComplete(@Nullable Person person) {
            return switch (person) {
                case Taxpayer t -> allNotNull(t.getBirthDate(), t.getRetirementDate(), t.getLifeExpectancy());
                case Dependant d -> d.getBirthDate() != null;
                case null -> false;
            };
        }
    }
}
