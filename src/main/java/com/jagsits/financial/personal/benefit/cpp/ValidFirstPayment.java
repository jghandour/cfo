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
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * ONE_START's first payment is not before a retirement pension can start ({@link CppRules#firstPaymentAt}).
 * Reported on starts.firstPayment.
 */
@Documented
@Constraint(validatedBy = ValidFirstPayment.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidFirstPayment {

    String message() default "must not be before {earliest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidFirstPayment, CppEstimateRequest> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getBirthDate() == null) {
                return true;
            }
            YearMonth firstPayment = request.getStarts() == null
                    ? null
                    : request.getStarts().findFirstPayment().orElse(null);
            var earliest = rules.firstPaymentAt(request.getBirthDate(), rules.earliestAge());
            if (firstPayment == null || !firstPayment.isBefore(earliest)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("starts")
                    .addPropertyNode("firstPayment")
                    .addConstraintViolation();
            return false;
        }
    }
}
