package com.jagsits.financial.planning.corporation.model;

import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** No owner, co-owner or earliest withdrawal date: money leaves it for a person only as a dividend or salary. */
@Documented
@Constraint(validatedBy = OwnedByCorporation.Validator.class)
@Target(TYPE_USE)
@Retention(RUNTIME)
@interface OwnedByCorporation {

    String message() default "doesn't apply to a corporation's account";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OwnedByCorporation, Account> {

        @Override
        public boolean isValid(@Nullable Account account, ConstraintValidatorContext context) {
            if (account == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (!account.heldByCorporations()) {
                violations.at("is not a kind of account a corporation holds", "_type");
                return false;
            }
            String message = context.getDefaultConstraintMessageTemplate();
            if (account.findOwnerId().isPresent()) {
                violations.at(message, "ownerId");
            }
            if (account.findCoOwnerId().isPresent()) {
                violations.at(message, "coOwnerId");
            }
            if (account.findPassesBy().isPresent()) {
                violations.at(message, "passesBy");
            }
            if (account.isRevocable()) {
                violations.at(message, "revocable");
            }
            return violations.none();
        }
    }
}
