package com.jagsits.financial.estate;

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

/**
 * An alter ego or joint trust has the facts its type rests on (ITA s. 248(1), a trust s. 104(4)(a) reaches through its
 * (iv)): created after 1999 ((ii.1); trustCreated), by a settlor who was 65 or older that day ((iv); settlorDateOfBirth);
 * its lifetime beneficiary's death, given, on or after the day it was created (lifetimeBeneficiaryDateOfDeath; may be
 * after the year's end when refiling an earlier year for a loss carried back across the death, s. 104(13.4)(a)), which
 * only these trusts have.
 */
@Documented
@Constraint(validatedBy = LifetimeBenefitTrust.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface LifetimeBenefitTrust {

    String message() default "must not be null for an alter ego or joint spousal or common-law partner trust";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<LifetimeBenefitTrust, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getTrustType() == null) {
                return true;
            }
            var death = request.findLifetimeBeneficiaryDateOfDeath();
            if (!request.getTrustType().isLifetimeBenefit()) {
                return death.isEmpty()
                        || violation(
                                context,
                                "lifetimeBeneficiaryDateOfDeath",
                                "must be null but for an alter ego or joint spousal or common-law partner trust");
            }
            var created = request.findTrustCreated();
            var born = request.findSettlorDateOfBirth();
            String required = context.getDefaultConstraintMessageTemplate();
            boolean valid = created.isPresent() || violation(context, "trustCreated", required);
            valid &= born.isPresent() || violation(context, "settlorDateOfBirth", required);
            if (!valid) {
                return false;
            }
            if (!rules.createdInTime(created.get())) {
                new Violations(context)
                        .parameter("year", rules.getLifetimeBenefitTrustsFrom().getYear() - 1)
                        .at("must be after {year}", "trustCreated");
                return false;
            }
            if (!rules.settlorOldEnough(born.get(), created.get())) {
                new Violations(context)
                        .parameter("age", rules.getSettlorAge())
                        .at("must be at least {age} years before trustCreated", "settlorDateOfBirth");
                return false;
            }
            if (death.isEmpty()) {
                return true;
            }
            if (death.get().isBefore(created.get())) {
                return violation(context, "lifetimeBeneficiaryDateOfDeath", "must not be before trustCreated");
            }
            return true;
        }

        private static boolean violation(ConstraintValidatorContext context, String field, String message) {
            new Violations(context).at(message, field);
            return false;
        }
    }
}
