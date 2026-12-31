package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.LockedInRules;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;

/**
 * A locked-in account's kind of life income fund (lockedInFund) one of its jurisdiction's, and given where the
 * jurisdiction tells kinds apart (the withdrawal limits calculator's rules, {@link LockedInRules#funds}).
 */
@Documented
@Constraint(validatedBy = LockedInFundOfJurisdiction.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface LockedInFundOfJurisdiction {

    String message() default "invalid locked-in fund";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<LockedInFundOfJurisdiction, ProjectionRequest> {

        private final LockedInRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getAccounts() == null) {
                return true;
            }
            var violations = new Violations(context);
            var accounts = request.getAccounts();
            for (int i = 0; i < accounts.size(); i++) {
                var account = accounts.get(i);
                if (account == null || !account.lockedIn()) {
                    continue;
                }
                var jurisdiction = account.findLockedInJurisdiction();
                if (jurisdiction.isEmpty() || !rules.jurisdictions().contains(jurisdiction.get())) {
                    continue;
                }
                var funds = rules.funds(jurisdiction.get());
                var fund = account.findLockedInFund();
                if (fund.isPresent() && !funds.contains(fund.get())) {
                    violations
                            .parameter("funds", String.join(", ", funds))
                            .at("must be one of {funds}", "accounts", i, "lockedInFund");
                } else if (fund.isEmpty() && funds.size() > 1) {
                    violations
                            .parameter("funds", String.join(", ", funds))
                            .at("must be given: {funds}", "accounts", i, "lockedInFund");
                }
            }
            return violations.none();
        }
    }
}
