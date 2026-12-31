package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A corporation distributing to its parent on the winding-up under s. 88(1) (its {@code distributedOnWindingUp}, or a
 * subsidiary whose {@code propertyDistributed}) pays no dividend (s. 88(1)(d.1)) and gets no refund: what it
 * distributes is fixed, so neither its payout, a capital dividend elected (T2054 line 100) nor an eligible designation is
 * given: each would be accepted and ignored.
 */
@Documented
@Constraint(validatedBy = NoPayoutOnADistribution.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface NoPayoutOnADistribution {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NoPayoutOnADistribution, CorporateTaxRequest> {

        static final String MESSAGE =
                "must be left out: a corporation distributing to its parent on the winding-up pays no dividend, so what"
                        + " it distributes is fixed";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            var refused = refused(request.getCorporations(), context.getDefaultConstraintMessageTemplate());
            if (refused.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            refused.forEach(violations::at);
            return false;
        }

        /** What the rule refuses of the corporations filed together, each on its path from their list. */
        static List<ValidationError> refused(List<CorporateTaxYear> all, String message) {
            var errors = new ArrayList<ValidationError>();
            for (int i = 0; i < all.size(); i++) {
                var c = all.get(i);
                if (c == null || c.findWindUp().isEmpty() || !distributes(c, all)) {
                    continue;
                }
                var windUp = c.findWindUp().get();
                var at = "corporations[" + i + "].windUp.";
                if (windUp.findFundsDistributed().isPresent()) {
                    errors.add(ValidationError.of(at + "fundsDistributed", message));
                }
                if (windUp.findCapitalDividendElected().isPresent()) {
                    errors.add(ValidationError.of(at + "capitalDividendElected", message));
                }
                if (windUp.findEligibleDividendDesignated().isPresent()) {
                    errors.add(ValidationError.of(at + "eligibleDividendDesignated", message));
                }
            }
            return errors;
        }

        private static boolean distributes(CorporateTaxYear c, List<CorporateTaxYear> all) {
            return c.findWindUp().map(WindUpYear::isDistributedOnWindingUp).orElse(false)
                    || all.stream()
                            .filter(Objects::nonNull)
                            .flatMap(p -> p.findWindUp().stream())
                            .flatMap(w -> w.getSubsidiaries().stream())
                            .filter(Objects::nonNull)
                            .anyMatch(
                                    s -> s.isPropertyDistributed() && c.getId().equals(s.getCorporationId()));
        }
    }
}
