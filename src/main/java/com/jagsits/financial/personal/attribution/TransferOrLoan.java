package com.jagsits.financial.personal.attribution;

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

/** A transfer or a loan, one of them (s. 74.4(3)(a) or (b)). */
@Documented
@Constraint(validatedBy = TransferOrLoan.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface TransferOrLoan {

    String message() default "must be a transfer or a loan, one of them";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TransferOrLoan, CorporateAttributionRequest> {

        @Override
        public boolean isValid(CorporateAttributionRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.findTransfer().isPresent() != request.findLoan().isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            violations.at(context.getDefaultConstraintMessageTemplate(), "transfer");
            return violations.none();
        }
    }
}
