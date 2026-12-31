package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;

/**
 * Each business's {@code toAccountId}, when set, belongs to or is co-owned by its owner. Unknown ids are reported on
 * the field itself ({@code @PlanReference}).
 */
@Documented
@Constraint(validatedBy = KnownBusinessReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownBusinessReferences {

    String message() default "must belong to or be co-owned by the business's owner";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownBusinessReferences, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var accounts = new HashMap<AccountId, Account>();
            for (var account : request.getAccounts()) {
                if (account != null && account.getId() != null) {
                    accounts.put(account.getId(), account);
                }
            }
            var businesses = request.getBusinesses();
            for (int i = 0; i < businesses.size(); i++) {
                var business = businesses.get(i);
                if (business == null || business.getOwnerId() == null) {
                    continue;
                }
                var toAccountId = business.findToAccountId().orElse(null);
                if (toAccountId == null) {
                    continue;
                }
                var account = accounts.get(toAccountId);
                if (account == null) {
                    continue; // reported on toAccountId (@PlanReference)
                }
                if (account instanceof RespAccount) {
                    violations.at(
                            "cannot deposit into an RESP account; use a transfer to contribute to an RESP",
                            "businesses",
                            i,
                            "toAccountId");
                    continue;
                }
                var ownerId = business.getOwnerId();
                boolean owned = ownerId.equals(account.findOwnerId().orElse(null))
                        || ownerId.equals(account.findCoOwnerId().orElse(null));
                if (!owned) {
                    violations.at(violations.defaultMessage(), "businesses", i, "toAccountId");
                }
            }
            return violations.none();
        }
    }
}
