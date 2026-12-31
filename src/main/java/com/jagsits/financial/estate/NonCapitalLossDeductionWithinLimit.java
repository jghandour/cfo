package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NonCapitalLossPeriod;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/**
 * The non-capital losses claimed are at most those the trust has that the year may deduct (s. 111(1)(a)): the losses of
 * the 20 taxation years immediately preceding, counted in the trust's own, none of a year ending before the first the
 * twenty apply to ({@link NonCapitalLossPeriod#TWENTY_YEARS_FROM}), and of the 3 immediately following; it has no limit
 * to the year's income. Reported on nonCapitalLossDeduction.
 */
@Documented
@Constraint(validatedBy = NonCapitalLossDeductionWithinLimit.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface NonCapitalLossDeductionWithinLimit {

    String message() default "must not be more than the unexpired nonCapitalLosses";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<NonCapitalLossDeductionWithinLimit, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            var claimed = request == null ? null : request.getNonCapitalLossDeduction();
            if (claimed == null || request.getNonCapitalLosses() == null) {
                return true;
            }
            var years = request.findTaxationYears(rules);
            if (years.isEmpty() || !claimed.isGreaterThan(unexpired(request.getNonCapitalLosses(), years.get()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "nonCapitalLossDeduction");
            return false;
        }

        private static Money unexpired(Map<LocalDate, Money> losses, TrustTaxationYears years) {
            return Money.sum(losses.entrySet().stream()
                    .filter(e -> e.getValue() != null)
                    .filter(e -> {
                        var yearsBefore = years.yearsBefore(e.getKey());
                        return yearsBefore.isEmpty()
                                || !NonCapitalLossPeriod.expired(e.getKey(), yearsBefore.getAsInt());
                    })
                    .map(Map.Entry::getValue)
                    .toList());
        }
    }
}
