package com.jagsits.financial.planning.optimization;

import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.person.PensionRules;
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
 * An age the pension can start at, from its earliest to its latest (the pension's rules, as the plan's own starts read
 * them).
 */
@Documented
@Constraint(validatedBy = PensionStartAge.Validator.class)
@Target(TYPE_USE)
@Retention(RUNTIME)
@interface PensionStartAge {

    LifeEvent.Pension value();

    String message() default "must be from {earliest} to {latest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<PensionStartAge, Integer> {

        private final PensionRules rules;
        private LifeEvent.Pension pension = LifeEvent.Pension.CPP;

        @Override
        public void initialize(PensionStartAge annotation) {
            pension = annotation.value();
        }

        // The age may be missing (@NotNull reports it).
        @Override
        public boolean isValid(@Nullable Integer age, ConstraintValidatorContext context) {
            if (age == null) {
                return true;
            }
            int earliest = earliest(rules, pension);
            int latest = latest(rules, pension);
            if (age >= earliest && age <= latest) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .addMessageParameter("latest", latest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addConstraintViolation();
            return false;
        }

        private static int earliest(PensionRules rules, LifeEvent.Pension pension) {
            return switch (pension) {
                case CPP -> rules.cppEarliestAge();
                case OAS -> rules.oasEarliestAge();
            };
        }

        private static int latest(PensionRules rules, LifeEvent.Pension pension) {
            return switch (pension) {
                case CPP -> rules.cppLatestAge();
                case OAS -> rules.oasLatestAge();
            };
        }
    }
}
