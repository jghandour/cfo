package com.jagsits.financial.planning.household.account;

import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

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

@Documented
@Constraint(validatedBy = OwnedByPerson.Validator.class)
@Target(TYPE_USE)
@Retention(RUNTIME)
public @interface OwnedByPerson {

    String message() default "must not be null";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OwnedByPerson, Account> {

        @Override
        public boolean isValid(@Nullable Account account, ConstraintValidatorContext context) {
            if (account == null) {
                return true;
            }
            var violations = new Violations(context);
            if (!account.heldByPeople()) {
                violations.at("is not a kind of account a person holds", "_type");
                return false;
            }
            var owner = account.findOwnerId();
            if (owner.isPresent() && isNotBlank(owner.get().value())) {
                return true;
            }
            violations.at(owner.isEmpty() ? "must not be null" : "must not be blank", "ownerId");
            return false;
        }
    }
}
