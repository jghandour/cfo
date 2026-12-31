package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.HashMap;
import org.jspecify.annotations.Nullable;

/**
 * A wound-up employer's holdings agree with its share classes: each holding names one of its classes, and a class's
 * holdings are no more than its issued shares.
 */
@Documented
@Constraint(validatedBy = ValidWoundUpShares.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidWoundUpShares {

    String message() default "holdings must agree with the corporation's share classes";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidWoundUpShares, PayrollRequest.WoundUp> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest.@Nullable WoundUp woundUp, ConstraintValidatorContext context) {
            if (woundUp == null || woundUp.getShareClasses() == null || woundUp.getShareholders() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var issued = new HashMap<ShareClassId, BigDecimal>();
            woundUp.getShareClasses().stream()
                    .filter(k -> k != null && k.getId() != null && k.getIssuedShares() != null)
                    .forEach(k -> issued.put(k.getId(), k.getIssuedShares()));
            var holdings = new HashMap<ShareClassId, BigDecimal>();
            for (int h = 0; h < woundUp.getShareholders().size(); h++) {
                var holding = woundUp.getShareholders().get(h);
                if (holding == null) {
                    continue;
                }
                var shareClass = holding.getShareClassId();
                if (shareClass != null && !issued.containsKey(shareClass)) {
                    violations.at("must be one of the corporation's share classes", "shareholders", h, "shareClassId");
                } else if (shareClass != null && holding.getShares() != null) {
                    holdings.merge(shareClass, holding.getShares(), BigDecimal::add);
                }
            }
            for (int k = 0; k < woundUp.getShareClasses().size(); k++) {
                var shareClass = woundUp.getShareClasses().get(k);
                if (shareClass == null || shareClass.getId() == null || shareClass.getIssuedShares() == null) {
                    continue;
                }
                if (holdings.getOrDefault(shareClass.getId(), BigDecimal.ZERO).compareTo(shareClass.getIssuedShares())
                        > 0) {
                    violations.at(
                            "must be at least the shares its shareholders hold", "shareClasses", k, "issuedShares");
                }
            }
            return violations.none();
        }
    }
}
