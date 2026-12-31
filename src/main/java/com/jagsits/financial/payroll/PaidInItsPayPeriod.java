package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import org.jspecify.annotations.Nullable;

/**
 * A pay paid on another day than its pay period's pay day (payDay, CPP Regulations s. 3) is a dated pay of a pay day,
 * on a frequency with pay days, paid in that period as far as the request can tell: on or before the pay day, in its
 * year, and after the period's start, the pay day being before the pay's own next date on its frequency. Reported on
 * payDay.
 */
@Documented
@Constraint(validatedBy = PaidInItsPayPeriod.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PaidInItsPayPeriod {

    String message() default "must be on or after payDate, before its next date on the pay's frequency";

    String undated() default "must be left out of a pay with no payDate";

    String notOnPayDay() default "must be left out of a pay notOnPayDay";

    String noPayDays() default "must be left out of a pay of a frequency with no pay days";

    String otherYear() default "must be in the pay's year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PaidInItsPayPeriod, PayPeriodRequest> {

        private String undated = "";
        private String notOnPayDay = "";
        private String noPayDays = "";
        private String otherYear = "";

        @Override
        public void initialize(PaidInItsPayPeriod annotation) {
            undated = annotation.undated();
            notOnPayDay = annotation.notOnPayDay();
            noPayDays = annotation.noPayDays();
            otherYear = annotation.otherYear();
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findPayDay().isEmpty() || request.getFrequency() == null) {
                return true;
            }
            String message =
                    refusal(request, request.findPayDay().get(), context.getDefaultConstraintMessageTemplate());
            if (message == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, "payDay");
            return false;
        }

        private @Nullable String refusal(PayPeriodRequest request, LocalDate payDay, String outsidePeriod) {
            var paid = request.findPayDate();
            if (paid.isEmpty()) {
                return undated;
            }
            if (request.isNotOnPayDay()) {
                return notOnPayDay;
            }
            Frequency frequency = request.getFrequency();
            if (!frequency.isRecurring() || !frequency.isDated()) {
                return noPayDays;
            }
            if (!Year.from(payDay).equals(Year.from(paid.get()))) {
                return otherYear;
            }
            LocalDate next =
                    frequency.paymentDates(paid.get()).skip(1).findFirst().orElseThrow();
            return payDay.isBefore(paid.get()) || !payDay.isBefore(next) ? outsidePeriod : null;
        }
    }
}
