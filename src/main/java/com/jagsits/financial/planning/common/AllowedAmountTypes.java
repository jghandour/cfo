package com.jagsits.financial.planning.common;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;

@Documented
@Constraint(validatedBy = AllowedAmountTypes.Validator.class)
@Target({FIELD, TYPE_USE})
@Retention(RUNTIME)
public @interface AllowedAmountTypes {

    Class<? extends PlanAmount>[] value();

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AllowedAmountTypes, PlanAmount> {

        private List<Class<? extends PlanAmount>> allowed = List.of();

        @Override
        public void initialize(AllowedAmountTypes annotation) {
            allowed = List.of(annotation.value());
        }

        // Which type a request named is its class, and no type can answer which fields take it.
        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(PlanAmount amount, ConstraintValidatorContext context) {
            if (amount == null || allowed.contains(amount.getClass())) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "_type");
            return false;
        }
    }
}
