package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * What s. 207.01(1) "designated amount" allows of the earlier years' figures: (a), a transfer designated "to the extent
 * that it does not exceed the total of all amounts transferred under paragraph 146(16)(a.2) ... on or before the date
 * of the designation less the total of all amounts previously designated under this paragraph", so the prior years'
 * designated transfers out (line 20) at most their transfers in (line 17); (b), a withdrawal designated within "the
 * total of all amounts contributed ... on or before the date of the designation less the total of all amounts
 * previously designated under this paragraph", so the prior years' designated withdrawals at most their contributions,
 * where those are given; and F (line 34), a sum of the lesser of each year's net transfers less F and a cap, at most the
 * transfers in, which no year's net transfers exceed. Each designation of the year is held to the definition's caps in
 * one walk by date, the calculator's (its refusals gathered with these by the normalizer).
 */
@Documented
@Constraint(validatedBy = PriorDesignationsWithinCaps.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PriorDesignationsWithinCaps {

    String message() default "must be at most the RRSP transfers in";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PriorDesignationsWithinCaps, FhsaRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable FhsaRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPriorRrspTransfersIn() == null
                    || request.getPriorDesignatedTransfersOut() == null
                    || request.getPriorRrspTransferOffsetF() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Money transferredIn = request.getPriorRrspTransfersIn();
            if (request.getPriorDesignatedTransfersOut().isGreaterThan(transferredIn)) {
                violations.at("must be at most priorRrspTransfersIn", "priorDesignatedTransfersOut");
            }
            if (request.getPriorRrspTransferOffsetF().isGreaterThan(transferredIn)) {
                violations.at("must be at most priorRrspTransfersIn", "priorRrspTransferOffsetF");
            }
            var contributed = request.findPriorContributions();
            if (contributed.isPresent()
                    && request.getPriorDesignatedWithdrawals() != null
                    && request.getPriorDesignatedWithdrawals().isGreaterThan(contributed.get())) {
                violations.at("must be at most priorContributions", "priorDesignatedWithdrawals");
            }
            return violations.none();
        }
    }
}
