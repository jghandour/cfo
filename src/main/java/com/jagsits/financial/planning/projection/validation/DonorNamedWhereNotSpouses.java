package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.UnionRelationship;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A donation names its donor where the plan's two taxpayers may not be spouses on a day it's given (before their union,
 * from its end, or with no union between them): a gift counts only for the individual who made it (ITA s. 118.1(1)
 * "total charitable gifts" (c)(i)(A)), and only spouses pool theirs, so the plan can't tell whose it is. A day an event
 * sets, or a recurring donation's last, is taken as any day.
 */
@Documented
@Constraint(validatedBy = DonorNamedWhereNotSpouses.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface DonorNamedWhereNotSpouses {

    String message() default
            "must be given: the plan's two taxpayers may not be spouses when it's given, and a gift is the individual's"
                    + " who made it (s. 118.1(1) \"total charitable gifts\")";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DonorNamedWhereNotSpouses, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getBudget() == null || request.getBudget().getExpenses() == null) {
                return true;
            }
            var taxpayers = request.getTaxpayers();
            var unionsListed = request.getRelationships().stream().anyMatch(UnionRelationship.class::isInstance);
            // No union listed: two taxpayers are a couple from before the plan, throughout it.
            if (taxpayers.size() != 2 || !unionsListed) {
                return true;
            }
            var unions = unionsBetween(request, taxpayers);
            var violations = new Violations(context);
            var expenses = request.getBudget().getExpenses();
            boolean valid = true;
            for (int i = 0; i < expenses.size(); i++) {
                var expense = expenses.get(i);
                if (expense == null
                        || expense.findCredit()
                                .filter(c -> c == Expense.Credit.DONATION)
                                .isEmpty()
                        || expense.findDonor().isPresent()) {
                    continue;
                }
                @Nullable
                LocalDate first = expense.findStarts()
                        .flatMap(PlanDate::findDate)
                        .orElse(request.findStartDate().orElse(null));
                @Nullable
                LocalDate last = expense.getFrequency() == Frequency.SINGLE
                        ? expense.findStarts().flatMap(PlanDate::findDate).orElse(null)
                        : expense.findEnds().flatMap(PlanDate::findDate).orElse(null);
                if (unions.stream().noneMatch(u -> spousesThroughout(u, first, last))) {
                    violations.at(violations.defaultMessage(), "budget", "expenses", i, "donor");
                    valid = false;
                }
            }
            return valid;
        }

        private static List<UnionRelationship> unionsBetween(ProjectionRequest request, List<Taxpayer> taxpayers) {
            var first = taxpayers.getFirst().getId();
            var second = taxpayers.getLast().getId();
            return request.getRelationships().stream()
                    .filter(UnionRelationship.class::isInstance)
                    .map(UnionRelationship.class::cast)
                    .filter(u ->
                            u.getPersonIds().contains(first) && u.getPersonIds().contains(second))
                    .toList();
        }

        /**
         * Whether the union covers the days from {@code first} (the plan's start where the donation's is an event's) to
         * {@code last} (null: any day): formed by the first (a start left out is before the plan; with no day to read,
         * a union with a start date isn't taken as formed), and not ended by the last (common-law ends at separation,
         * s. 248(1); a marriage ends only at divorce, not separation).
         */
        private static boolean spousesThroughout(
                UnionRelationship union, @Nullable LocalDate first, @Nullable LocalDate last) {
            boolean formed = union.findStartDate()
                    .map(start -> first != null && !start.isAfter(first))
                    .orElse(true);
            var endedOn = union.getType() == UnionRelationship.Type.COMMON_LAW
                    ? union.findEndDate()
                    : union.findDivorceDate();
            boolean together =
                    endedOn.map(end -> last != null && last.isBefore(end)).orElse(true);
            return formed && together;
        }
    }
}
