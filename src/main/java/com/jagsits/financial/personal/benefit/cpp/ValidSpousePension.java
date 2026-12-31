package com.jagsits.financial.personal.benefit.cpp;

import static java.lang.annotation.ElementType.TYPE;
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

/**
 * An assignment's spouse's own retirement pension is first paid no earlier than theirs can start
 * ({@link CppRules#firstPaymentAt}). Reported on firstPayment.
 */
@Documented
@Constraint(validatedBy = ValidSpousePension.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidSpousePension {

    String message() default "must not be before {earliest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidSpousePension, CppCalculator.ContributingSpouse> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.ContributingSpouse spouse, ConstraintValidatorContext context) {
            if (spouse == null || spouse.getBirthDate() == null || spouse.getFirstPayment() == null) {
                return true;
            }
            var earliest = rules.firstPaymentAt(spouse.getBirthDate(), rules.earliestAge());
            if (!spouse.getFirstPayment().isBefore(earliest)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("firstPayment")
                    .addConstraintViolation();
            return false;
        }
    }
}
