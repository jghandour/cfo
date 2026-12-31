package com.jagsits.financial.planning.person;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Checked as the OAS estimate checks them ({@link PensionRules#oasPeriodAbroadFromProblem},
 * {@link PensionRules#oasPeriodAbroadToProblem}).
 */
@Documented
@Constraint(validatedBy = ValidOasPeriodsAbroad.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidOasPeriodsAbroad {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidOasPeriodsAbroad, Taxpayer> {

        private final PensionRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || person.findOas().isEmpty()
                    || person.findOas().get().getPeriodsAbroad() == null) {
                return true;
            }
            var periods = person.findOas().get().getPeriodsAbroad();
            var violations = new Violations(context);
            @Nullable PeriodAbroad previous = null;
            for (int i = 0; i < periods.size(); i++) {
                var period = periods.get(i);
                if (period == null || period.getFrom() == null) {
                    previous = null;
                    continue;
                }
                String from = rules.oasPeriodAbroadFromProblem(person.getBirthDate(), period, previous);
                if (from != null) {
                    violations.at(from, "oas", "periodsAbroad", i, "from");
                }
                String to = rules.oasPeriodAbroadToProblem(person.getBirthDate(), period);
                if (to != null) {
                    violations.at(to, "oas", "periodsAbroad", i, "to");
                }
                previous = period;
            }
            return violations.none();
        }
    }
}
