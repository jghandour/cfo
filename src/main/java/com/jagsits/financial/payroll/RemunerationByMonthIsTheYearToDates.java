package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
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
 * The year to date's remuneration by month, where given, is its remuneration (or, without one, its pensionable
 * earnings) month by month: their total the same. Reported on remunerationByMonth.
 */
@Documented
@Constraint(validatedBy = RemunerationByMonthIsTheYearToDates.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RemunerationByMonthIsTheYearToDates {

    String message() default "must total the year to date's remuneration";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RemunerationByMonthIsTheYearToDates, PayPeriodRequest.YearToDate> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest.YearToDate toDate, ConstraintValidatorContext context) {
            if (toDate == null
                    || toDate.getRemunerationByMonth() == null
                    || toDate.getRemunerationByMonth().isEmpty()
                    || toDate.getPensionableEarnings() == null
                    || toDate.getRemunerationByMonth().values().stream().anyMatch(Objects::isNull)) {
                return true;
            }
            Money total = Money.sum(toDate.getRemunerationByMonth().values());
            if (total.equals(toDate.remunerationOr(toDate.getPensionableEarnings()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "remunerationByMonth");
            return false;
        }
    }
}
