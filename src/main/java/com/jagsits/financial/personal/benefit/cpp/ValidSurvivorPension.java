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
 * The survivor's own retirement pension is first paid no earlier than theirs can start
 * ({@link CppRules#firstPaymentAt}), reported on retirementPension.firstPayment; each rework of it is from a month
 * after its first payment and after the rework before (s. 46(4): "a retirement pension that was payable"), reported
 * on its from.
 */
@Documented
@Constraint(validatedBy = ValidSurvivorPension.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidSurvivorPension {

    String message() default "must not be before {earliest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidSurvivorPension, CppCalculator.Survivor> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.Survivor survivor, ConstraintValidatorContext context) {
            if (survivor == null || survivor.getBirthDate() == null) {
                return true;
            }
            var own = survivor.findRetirementPension().orElse(null);
            if (own == null || own.getFirstPayment() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            var earliest = rules.firstPaymentAt(survivor.getBirthDate(), rules.earliestAge());
            if (own.getFirstPayment().isBefore(earliest)) {
                context.unwrap(HibernateConstraintValidatorContext.class)
                        .addMessageParameter("earliest", earliest)
                        .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                        .addPropertyNode("retirementPension")
                        .addPropertyNode("firstPayment")
                        .addConstraintViolation();
                valid = false;
            }
            YearMonth previous = own.getFirstPayment();
            var reworked = own.getReworked();
            for (int i = 0; reworked != null && i < reworked.size(); i++) {
                var change = reworked.get(i);
                if (change == null || change.getFrom() == null) {
                    continue;
                }
                if (!change.getFrom().isAfter(previous)) {
                    context.unwrap(HibernateConstraintValidatorContext.class)
                            .addMessageParameter("month", previous)
                            .buildConstraintViolationWithTemplate("must be after {month}")
                            .addPropertyNode("retirementPension")
                            .addPropertyNode("reworked")
                            .addPropertyNode("from")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                    valid = false;
                }
                previous = change.getFrom();
            }
            return valid;
        }
    }
}
