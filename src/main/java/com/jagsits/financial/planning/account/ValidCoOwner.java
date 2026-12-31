package com.jagsits.financial.planning.account;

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

@Documented
@Constraint(validatedBy = ValidCoOwner.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidCoOwner {

    String message() default "must differ from ownerId";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidCoOwner, Account> {

        @Override
        public boolean isValid(Account account, ConstraintValidatorContext context) {
            var coOwner = account.findCoOwnerId();
            if (coOwner.isEmpty()
                    || account.findOwnerId().filter(coOwner.get()::equals).isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "coOwnerId");
            return false;
        }
    }
}
