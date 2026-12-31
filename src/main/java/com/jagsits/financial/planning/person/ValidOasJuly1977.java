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
import lombok.RequiredArgsConstructor;

/**
 * Checked as the OAS estimate checks them ({@link PensionRules#oasJuly1977Problem},
 * {@link PensionRules#oasResidentInCanadaSinceProblem}).
 */
@Documented
@Constraint(validatedBy = ValidOasJuly1977.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidOasJuly1977 {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidOasJuly1977, Taxpayer> {

        private final PensionRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Taxpayer person, ConstraintValidatorContext context) {
            if (person == null || person.findOas().isEmpty()) {
                return true;
            }
            var oas = person.findOas().get();
            var violations = new Violations(context);
            var status = oas.findStatusOnJuly1977().map(s -> rules.oasJuly1977Problem(person.getBirthDate(), s));
            if (status.isPresent()) {
                violations.at(status.get(), "oas", "statusOnJuly1977");
            }
            var since = oas.findResidentInCanadaSince()
                    .map(day ->
                            rules.oasResidentInCanadaSinceProblem(person.getBirthDate(), oas.getPeriodsAbroad(), day));
            if (since.isPresent()) {
                violations.at(since.get(), "oas", "residentInCanadaSince");
            }
            return violations.none();
        }
    }
}
