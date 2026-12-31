package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;

/**
 * A corporation's account ids differ from the household's, from other corporations' (each list is unique on its own)
 * and from the corporations' ids: an account names the payer of its dividends on its corporation's Schedule 3, one
 * outside the corporate tax request.
 */
@Documented
@Constraint(validatedBy = UniqueAccountIds.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface UniqueAccountIds {

    String message() default "includes an account id used elsewhere in the plan: {id}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<UniqueAccountIds, ProjectionRequest> {

        @Override
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var ids = PlanIds.of(context);
            var seen = new HashSet<>(ids.accounts());
            ids.corporations().forEach(id -> seen.add(AccountId.of(id.value())));
            var violations = new Violations(context);
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var own = new HashSet<AccountId>();
                for (var account : corporations.get(i).getAccounts()) {
                    var id = account == null ? null : account.getId();
                    if (id == null || !own.add(id)) {
                        continue;
                    }
                    if (!seen.add(id)) {
                        violations
                                .parameter("id", id.value())
                                .at(violations.defaultMessage(), "corporations", i, "accounts");
                    }
                }
            }
            return violations.none();
        }
    }
}
