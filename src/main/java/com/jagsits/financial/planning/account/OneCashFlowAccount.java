package com.jagsits.financial.planning.account;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;

/** Reported on the second, e.g. "accounts[1].cashFlowAccount". */
@Documented
@Constraint(validatedBy = OneCashFlowAccount.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface OneCashFlowAccount {

    String message() default "only one account can be the cash-flow account";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OneCashFlowAccount, List<? extends Account>> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(List<? extends Account> accounts, ConstraintValidatorContext context) {
            if (accounts == null) {
                return true;
            }
            boolean seen = false;
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i) == null || !accounts.get(i).isCashFlowAccount()) {
                    continue;
                }
                if (seen) {
                    var violations = new Violations(context);
                    violations.at(violations.defaultMessage(), i, "cashFlowAccount");
                    return false;
                }
                seen = true;
            }
            return true;
        }
    }
}
