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
import org.jspecify.annotations.Nullable;

/**
 * Checks a person's infirmity dates: {@code infirm} is not combined with {@code infirmFrom}/{@code infirmTo},
 * {@code infirmTo} is not before {@code infirmFrom}, and neither date precedes {@code birthDate}.
 */
@Documented
@Constraint(validatedBy = ValidInfirmity.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidInfirmity {

    String message() default "invalid infirmity range";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidInfirmity, Person> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Person person, ConstraintValidatorContext context) {
            if (person == null) {
                return true;
            }
            var from = person.findInfirmFrom();
            var to = person.findInfirmTo();
            var violations = new Violations(context);
            if (person.isInfirm() && (from.isPresent() || to.isPresent())) {
                violations.at("must not be set together with infirmFrom or infirmTo", "infirm");
            }
            if (from.isPresent() && to.isPresent() && to.get().isBefore(from.get())) {
                violations.at("must not be before infirmFrom", "infirmTo");
            }
            var birthDate = person.getBirthDate();
            if (birthDate != null) {
                if (from.filter(d -> d.isBefore(birthDate)).isPresent()) {
                    violations.at("must not be before birthDate", "infirmFrom");
                }
                if (to.filter(d -> d.isBefore(birthDate)).isPresent()) {
                    violations.at("must not be before birthDate", "infirmTo");
                }
            }
            return violations.none();
        }
    }
}
