package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * No withdrawal after the year the plan must be terminated in: the 35th following the year it was entered into, the
 * 40th for a specified plan (ITA s. 146.1(2)(i)). A plan's terms end it by then, so a payment out of it later is
 * refused rather than taken in breach. A year after it with no withdrawal is worked: nothing is left to pay out.
 */
@Documented
@Constraint(validatedBy = WithdrawalsBeforeTermination.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WithdrawalsBeforeTermination {

    String message() default "is after the year the plan must be terminated in (s. 146.1(2)(i))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<WithdrawalsBeforeTermination, RespRequest> {

        private final RespRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable RespRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findPlanOpenedYear().isEmpty()) {
                return true;
            }
            Year last = request.findPlanOpenedYear().get().plusYears(rules.terminationYears(request.isSpecifiedPlan()));
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var withdrawals = request.getWithdrawals();
            for (int i = 0; i < withdrawals.size(); i++) {
                var c = withdrawals.get(i);
                if (c == null || c.getDate() == null || !Year.from(c.getDate()).isAfter(last)) {
                    continue;
                }
                violations.at(context.getDefaultConstraintMessageTemplate(), "withdrawals", i);
            }
            return violations.none();
        }
    }
}
