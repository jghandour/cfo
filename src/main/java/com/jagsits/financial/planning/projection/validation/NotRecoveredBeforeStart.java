package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.planning.projection.ProjectionRequest;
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
 * A salary's {@code deductionsNotRecovered} are of pays before the plan's first year, which the plan's payroll starts
 * in January, each still recoverable in it: its 12 months end on or after that year's first day (one that ended before
 * lapsed then, its benefit that year's; CPP Act s. 21(4), EI Act s. 82(6)). Each amount within its year's maximum, the
 * payroll calculator's limits ({@code DeductionNotRecovered.reportPastItsYear}).
 */
@Documented
@Constraint(validatedBy = NotRecoveredBeforeStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface NotRecoveredBeforeStart {

    String message() default "must be before the plan's first year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Created by Spring's constraint validator factory, which injects the contribution tables. */
    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<NotRecoveredBeforeStart, ProjectionRequest> {

        private final ContributionTables tables;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            Year first = Year.from(request.getStartDate());
            var incomes = request.getIncomes();
            for (int i = 0; i < incomes.size(); i++) {
                var income = incomes.get(i);
                var entries = income.deductionsNotRecovered();
                if (entries == null) {
                    continue;
                }
                for (int n = 0; n < entries.size(); n++) {
                    var entry = entries.get(n);
                    if (entry == null || entry.getPayDate() == null) {
                        continue;
                    }
                    Year paid = Year.from(entry.getPayDate());
                    if (!paid.isBefore(first)) {
                        violations.at(
                                violations.defaultMessage(), "incomes", i, "deductionsNotRecovered", n, "payDate");
                    } else if (entry.lastDay().isBefore(first.atDay(1))) {
                        violations.at(
                                "must be within the 12 months before the plan's first year",
                                "incomes",
                                i,
                                "deductionsNotRecovered",
                                n,
                                "payDate");
                    }
                    entry.reportPastItsYear(
                            tables,
                            InflationIndex.of(paid, Rate.ZERO),
                            violations,
                            "incomes",
                            i,
                            "deductionsNotRecovered",
                            n);
                }
            }
            return violations.none();
        }
    }
}
