package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/**
 * The minimum tax carryover claimed is at most the unexpired carryover of the 7 immediately preceding taxation years
 * (s. 120.2(1)(a)). Its limit of (b) is the return's, which takes the claim down to it. Reported on
 * minimumTaxCarryoverClaimed.
 */
@Documented
@Constraint(validatedBy = MinimumTaxCarryoverClaimedWithinLimit.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface MinimumTaxCarryoverClaimedWithinLimit {

    String message() default "must not be more than the unexpired minimum tax carryover";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<MinimumTaxCarryoverClaimedWithinLimit, EstateIncomeTaxRequest> {

        private final PersonalTaxRules taxRules;

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            var claimed = request == null ? null : request.getMinimumTaxCarryoverClaimed();
            if (claimed == null) {
                return true;
            }
            var years = request.findTaxationYears(rules);
            if (years.isEmpty() || !claimed.isGreaterThan(available(request, years.get()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "minimumTaxCarryoverClaimed");
            return false;
        }

        /** The buckets of the seven taxation years immediately preceding, counted in the trust's own; else the lump. */
        private Money available(EstateIncomeTaxRequest request, TrustTaxationYears years) {
            var carried = request.getMinimumTaxCarriedForward();
            if (carried != null && !carried.isEmpty()) {
                int carryForwardYears = taxRules.minimumTaxCarryForwardYears(request.getYear());
                return Money.sum(carried.entrySet().stream()
                        .filter(e -> e.getValue() != null)
                        .filter(e -> {
                            var yearsBefore = years.yearsBefore(e.getKey());
                            return yearsBefore.isPresent() && yearsBefore.getAsInt() <= carryForwardYears;
                        })
                        .map(Map.Entry::getValue)
                        .toList());
            }
            return request.getMinimumTaxCarryover() == null ? Money.ZERO : request.getMinimumTaxCarryover();
        }
    }
}
