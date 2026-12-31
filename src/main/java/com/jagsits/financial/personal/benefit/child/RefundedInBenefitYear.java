package com.jagsits.financial.personal.benefit.child;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.YearMonth;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/** The last month an earlier assessment paid is the benefit year's (July to June). Reported on {@code refunded.through}. */
@Documented
@Constraint(validatedBy = RefundedInBenefitYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RefundedInBenefitYear {

    String message() default "must be a month of the benefit year, {first} to {last}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<RefundedInBenefitYear, ChildBenefitRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(ChildBenefitRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findBenefitYear().isEmpty()) {
                return true;
            }
            var refunded = request.findRefunded();
            if (refunded.isEmpty() || refunded.get().getThrough() == null) {
                return true;
            }
            YearMonth first = request.getBenefitYear().firstMonth();
            YearMonth last = first.plusMonths(11);
            YearMonth through = refunded.get().getThrough();
            if (!through.isBefore(first) && !through.isAfter(last)) {
                return true;
            }
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("first", first)
                    .addMessageParameter("last", last);
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "refunded", "through");
            return false;
        }
    }
}
