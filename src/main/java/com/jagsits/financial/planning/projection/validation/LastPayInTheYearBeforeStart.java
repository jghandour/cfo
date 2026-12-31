package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;

/** A salary's {@code lastPayLastYear} is paid in the year before the plan's start's, which the plan doesn't pay. */
@Documented
@Constraint(validatedBy = LastPayInTheYearBeforeStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface LastPayInTheYearBeforeStart {

    String message() default "must be in the year before the plan's start";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<LastPayInTheYearBeforeStart, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var yearBefore = Year.from(request.getStartDate()).minusYears(1);
            var incomes = request.getIncomes();
            for (int i = 0; i < incomes.size(); i++) {
                var income = incomes.get(i);
                var last = income.findLastPayLastYear().orElse(null);
                if (last != null
                        && last.getPayDate() != null
                        && !Year.from(last.getPayDate()).equals(yearBefore)) {
                    violations.at(violations.defaultMessage(), "incomes", i, "lastPayLastYear", "payDate");
                }
            }
            return violations.none();
        }
    }
}
