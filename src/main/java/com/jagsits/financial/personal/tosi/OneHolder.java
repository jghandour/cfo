package com.jagsits.financial.personal.tosi;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** A shareholder names an individual or a corporation, not both. */
@Documented
@Constraint(validatedBy = OneHolder.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OneHolder {

    String message() default "must name an individual or a corporation, not both";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OneHolder, TosiRequest.Shareholder> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TosiRequest.Shareholder holder, ConstraintValidatorContext context) {
            return holder == null
                    || holder.findPersonId().isPresent()
                            != holder.findCorporationId().isPresent();
        }
    }
}
