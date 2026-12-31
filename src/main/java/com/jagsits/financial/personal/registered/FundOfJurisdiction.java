package com.jagsits.financial.personal.registered;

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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A LIF's kind one of its jurisdiction's ({@link LockedInRules#funds}); where the jurisdiction tells kinds apart, given
 * with what reads it: unlocking (only one kind may have the one-time unlock) or money from another fund at set-up
 * (which other fund's money counts may differ by kind).
 */
@Documented
@Constraint(validatedBy = FundOfJurisdiction.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface FundOfJurisdiction {

    String message() default "must be one of the jurisdiction's funds";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<FundOfJurisdiction, WithdrawalLimitsRequest.Lif> {

        private final LockedInRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(WithdrawalLimitsRequest.@Nullable Lif lif, ConstraintValidatorContext context) {
            if (lif == null
                    || lif.getJurisdiction() == null
                    || !rules.jurisdictions().contains(lif.getJurisdiction())) {
                return true;
            }
            var funds = rules.funds(lif.getJurisdiction());
            var fund = lif.findFund();
            String message;
            if (fund.isPresent()) {
                if (funds.contains(fund.get())) {
                    return true;
                }
                message = "must be one of {funds}";
            } else {
                boolean read = lif.findUnlocking().isPresent()
                        || (lif.getFromAnotherLifAtSetUp() != null
                                && lif.getFromAnotherLifAtSetUp().isPositive());
                if (funds.size() == 1 || !read) {
                    return true;
                }
                message = "must be given: {funds}";
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).parameter("funds", String.join(", ", funds)).at(message, "fund");
            return false;
        }
    }
}
