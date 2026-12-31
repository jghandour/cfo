package com.jagsits.financial.corporate.tax;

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
import java.util.List;

@Documented
@Constraint(validatedBy = PayoutSharesGiven.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PayoutSharesGiven {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /**
     * Each subsidiary a wind-up lists has its payout share given: the year's own work reads it. Checked on a corporate
     * tax request and, through {@link CorporateTaxRequest#refused}, on every corporation group another calculator files.
     */
    class Validator implements ConstraintValidator<PayoutSharesGiven, CorporateTaxRequest> {

        static final String MESSAGE = "must not be null";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String message, Violations violations) {
            var corporations = request.getCorporations();
            if (corporations == null) {
                return;
            }
            for (int i = 0; i < corporations.size(); i++) {
                var windUp = corporations.get(i) == null
                        ? null
                        : corporations.get(i).findWindUp().orElse(null);
                if (windUp == null || windUp.getSubsidiaries() == null) {
                    continue;
                }
                var subsidiaries = windUp.getSubsidiaries();
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var subsidiary = subsidiaries.get(j);
                    if (subsidiary != null
                            && !subsidiary.hasPayoutShare()
                            && subsidiary.findShares().isEmpty()
                            && subsidiary.findIssuedShares().isEmpty()
                            && !listedPayingOut(corporations, corporations.get(i), subsidiary)) {
                        violations.at(message, "corporations", i, "windUp", "subsidiaries", j, "payoutShare");
                    }
                }
            }
        }

        /**
         * Whether its own wind-up lists the parent by class and it pays out (its property not distributed): its part
         * what its classes pay it, so none is given (ParentsOfTheWindUps).
         */
        @SuppressWarnings("ConstantValue")
        private static boolean listedPayingOut(
                List<CorporateTaxYear> corporations, CorporateTaxYear parent, Subsidiary subsidiary) {
            return !subsidiary.isPropertyDistributed()
                    && parent.getId() != null
                    && subsidiary.getCorporationId() != null
                    && corporations.stream()
                            .anyMatch(c -> c != null
                                    && subsidiary.getCorporationId().equals(c.getId())
                                    && c.findWindUp()
                                            .filter(w -> w.getShareClasses() != null && w.getShareholders() != null)
                                            .filter(w -> w.listsByClass(parent.getId()))
                                            .isPresent());
        }
    }
}
