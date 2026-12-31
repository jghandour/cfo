package com.jagsits.financial.personal.tax;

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
 * A parent or grandparent dependant is adult age or older: what the engine gives one under adult age (the caregiver
 * amount for an infirm child, ITA s. 118(1)(b.1), and a province's for children) is a child's. Reported on age.
 */
@Documented
@Constraint(validatedBy = ParentsAreAdults.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ParentsAreAdults {

    String message() default "must be at least 18 for a parent or grandparent";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ParentsAreAdults, PersonalTaxRequest.Dependant> {

        private final PersonalTaxRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Dependant dependant, ConstraintValidatorContext context) {
            if (dependant == null
                    || dependant.getType() != PersonalTaxRequest.Dependant.Type.PARENT_OR_GRANDPARENT
                    || dependant.getAge() >= rules.adultFromAge()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "age");
            return false;
        }
    }
}
