package com.jagsits.financial.personal.benefit.oas;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.BenefitYear;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.YearMonth;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * A statement of estimated income is for the asked month's payment period: its event in the period (OAS Act s. 14(2)
 * to (4)) or in the eighteen months before it (s. 14(5), (6): the last calendar year ending before it, or a month
 * after that year and before the period). Reported on each statement's month.
 */
@Documented
@Constraint(validatedBy = EstimatedIncomeForPeriod.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EstimatedIncomeForPeriod {

    String message() default
            "must be from {from} to {to}: the payment period of the month asked or the 18 months"
                    + " before it (OAS Act s. 14(2) to (6))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EstimatedIncomeForPeriod, GisRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || (request.findMonth().isEmpty() && request.findYear().isEmpty())) {
                return true;
            }
            var period = BenefitYear.of(request.askedMonth());
            boolean valid = valid(period, request.findEstimatedIncome().orElse(null), "estimatedIncome", context);
            return valid(period, request.findSpouseEstimatedIncome().orElse(null), "spouseEstimatedIncome", context)
                    && valid;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean valid(
                BenefitYear period,
                GisRequest.@Nullable EstimatedIncome statement,
                String field,
                ConstraintValidatorContext context) {
            if (statement == null || statement.getMonth() == null || statement.isForPeriod(period)) {
                return true;
            }
            YearMonth last = period.months().getLast();
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("from", period.baseYear().atMonth(1))
                    .addMessageParameter("to", last)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode(field)
                    .addPropertyNode("month")
                    .addConstraintViolation();
            return false;
        }
    }
}
