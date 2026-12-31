package com.jagsits.financial.planning.person;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/** Checked as the OAS estimate checks it ({@link PensionRules#oasResidenceBefore1952Problem}). */
@Documented
@Constraint(validatedBy = ValidOasResidenceBefore1952.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidOasResidenceBefore1952 {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidOasResidenceBefore1952, Taxpayer> {

        private final PensionRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Taxpayer person, ConstraintValidatorContext context) {
            if (person == null) {
                return true;
            }
            var problem = person.findOas()
                    .flatMap(oas -> Optional.ofNullable(rules.oasResidenceBefore1952Problem(
                            person.getBirthDate(),
                            oas.findResidencyYears().orElse(null),
                            oas.getResidencyMonths(),
                            oas.getResidencyMonthsBefore1952())))
                    .orElse(null);
            if (problem == null) {
                return true;
            }
            new Violations(context).at(problem, "oas", "residencyMonthsBefore1952");
            return false;
        }
    }
}
