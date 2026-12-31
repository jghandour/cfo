package com.jagsits.financial.personal.shareholder;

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

/**
 * By each repayment's day, no more is repaid than was lent by then (an advance lent that day included): the excess would
 * repay no debt of the shareholder's.
 */
@Documented
@Constraint(validatedBy = RepaidNoMoreThanOwed.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface RepaidNoMoreThanOwed {

    String message() default "must not repay more than is owed";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RepaidNoMoreThanOwed, ShareholderDebtRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ShareholderDebtRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getAdvances() == null || request.getRepayments() == null) {
                return true;
            }
            var advances = request.getAdvances();
            var repayments = request.getRepayments();
            if (advances.stream().anyMatch(a -> a == null || a.getAmount() == null)
                    || repayments.stream().anyMatch(r -> r == null || r.getAmount() == null)) {
                return true;
            }
            if (repayments.stream().anyMatch(r -> r.getDate() == null)) {
                return true;
            }
            if (!request.repaysMoreThanLent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            violations.at(context.getDefaultConstraintMessageTemplate(), "repayments");
            return violations.none();
        }
    }
}
