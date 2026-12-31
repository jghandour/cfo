package com.jagsits.financial.payroll;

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
import java.util.Objects;

/**
 * The year to date is what was paid before the first pay given, so it was paid in no month after that pay's (its date's,
 * or the month the year's pays place it in). Reported on yearToDate.remunerationByMonth.
 */
@Documented
@Constraint(validatedBy = RemunerationByMonthBeforeTheFirstPay.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RemunerationByMonthBeforeTheFirstPay {

    String message() default "must have no month after the first pay's";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RemunerationByMonthBeforeTheFirstPay, PayrollRequest.Employee> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest.Employee employee, ConstraintValidatorContext context) {
            if (employee == null
                    || employee.getYearToDate() == null
                    || employee.getYearToDate().getRemunerationByMonth() == null
                    || employee.getPays() == null
                    || employee.getPays().isEmpty()) {
                return true;
            }
            var first = employee.getPays().getFirst();
            if (first == null || first.findYear().isEmpty() || first.getFrequency() == null) {
                return true;
            }
            int month = employee.firstPayMonth();
            if (employee.getYearToDate().getRemunerationByMonth().keySet().stream()
                    .filter(Objects::nonNull)
                    .allMatch(m -> m <= month)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .at(context.getDefaultConstraintMessageTemplate(), "yearToDate", "remunerationByMonth");
            return false;
        }
    }
}
