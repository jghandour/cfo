package com.jagsits.financial.personal.benefit.cpp;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * One of the start ages the estimate gives, from the earliest to the latest ({@link CppRules}).
 */
@Documented
@Constraint(validatedBy = EstimatedStartAge.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
@interface EstimatedStartAge {

    String message() default "must be from {earliest} to {latest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<EstimatedStartAge, Integer> {

        private final CppRules rules;

        @Override
        public boolean isValid(@Nullable Integer age, ConstraintValidatorContext context) {
            if (age == null || (age >= rules.earliestAge() && age <= rules.latestAge())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", rules.earliestAge())
                    .addMessageParameter("latest", rules.latestAge())
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addConstraintViolation();
            return false;
        }
    }
}
