package com.jagsits.financial.personal.benefit.credit;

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
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * The months asked for are the benefit year's (July to June) and the last is not before the first. Reported on the
 * month at fault.
 */
@Documented
@Constraint(validatedBy = ValidMonths.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidMonths {

    String message() default "must be a month of the benefit year, {first} to {last}";

    String orderMessage() default "must not be before the first month, {firstMonth}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidMonths, SalesTaxCreditCalculator.SalesTaxCreditsRequest> {

        private String orderMessage = "";

        @Override
        public void initialize(ValidMonths constraint) {
            orderMessage = constraint.orderMessage();
        }

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(
                SalesTaxCreditCalculator.SalesTaxCreditsRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findBenefitYear().isEmpty()) {
                return true;
            }
            YearMonth first = request.getBenefitYear().firstMonth();
            YearMonth last = first.plusMonths(11);
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("first", first)
                    .addMessageParameter("last", last);
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            var firstAsked = request.findFirstMonth();
            if (firstAsked.isPresent() && !within(firstAsked.get(), first, last)) {
                report(hibernate, "firstMonth", context.getDefaultConstraintMessageTemplate());
                valid = false;
            }
            var lastAsked = request.findLastMonth();
            if (lastAsked.isPresent() && !within(lastAsked.get(), first, last)) {
                report(hibernate, "lastMonth", context.getDefaultConstraintMessageTemplate());
                valid = false;
            } else if (lastAsked.isPresent()
                    && firstAsked.isPresent()
                    && lastAsked.get().isBefore(firstAsked.get())) {
                hibernate.addMessageParameter("firstMonth", firstAsked.get());
                report(hibernate, "lastMonth", orderMessage);
                valid = false;
            }
            return valid;
        }

        private static boolean within(YearMonth month, YearMonth first, YearMonth last) {
            return !month.isBefore(first) && !month.isAfter(last);
        }

        private static void report(HibernateConstraintValidatorContext context, String property, String template) {
            context.buildConstraintViolationWithTemplate(template)
                    .addPropertyNode(property)
                    .addConstraintViolation();
        }
    }
}
