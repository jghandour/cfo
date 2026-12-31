package com.jagsits.financial.common.affiliation;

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
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's holdings agree with themselves: each holding is of one of its share classes, no holder is the
 * corporation itself, and a class's holdings are no more than its issued shares.
 */
@Documented
@Constraint(validatedBy = ConsistentHoldings.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ConsistentHoldings {

    String message() default "holdings must agree with the corporation's share classes";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ConsistentHoldings, Shareholdings> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Shareholdings held, ConstraintValidatorContext context) {
            if (held == null || held.getShareClasses() == null || held.getShareholders() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var issued = new HashMap<ShareClassId, BigDecimal>();
            held.getShareClasses().stream()
                    .filter(k -> k != null && k.getId() != null && k.getIssuedShares() != null)
                    .forEach(k -> issued.put(k.getId(), k.getIssuedShares()));
            var holdings = new HashMap<ShareClassId, BigDecimal>();
            for (int h = 0; h < held.getShareholders().size(); h++) {
                var holding = held.getShareholders().get(h);
                if (holding == null) {
                    continue;
                }
                var holder = holding.getHolderId();
                if (holder != null
                        && holder.findCorporation()
                                .filter(c -> c.equals(held.getCorporationId()))
                                .isPresent()) {
                    violations.at("must not be the corporation itself", "shareholders", h, "holderId");
                }
                var shareClass = holding.getShareClassId();
                if (shareClass != null && !issued.containsKey(shareClass)) {
                    violations.at("must be one of the corporation's share classes", "shareholders", h, "shareClassId");
                } else if (shareClass != null && holding.getShares() != null) {
                    holdings.merge(shareClass, holding.getShares(), BigDecimal::add);
                }
            }
            overIssued(held, holdings, violations);
            return violations.none();
        }

        private static void overIssued(
                Shareholdings held, Map<ShareClassId, BigDecimal> holdings, Violations violations) {
            for (int k = 0; k < held.getShareClasses().size(); k++) {
                var shareClass = held.getShareClasses().get(k);
                if (shareClass == null || shareClass.getId() == null || shareClass.getIssuedShares() == null) {
                    continue;
                }
                if (holdings.getOrDefault(shareClass.getId(), BigDecimal.ZERO).compareTo(shareClass.getIssuedShares())
                        > 0) {
                    violations.at(
                            "must be at least the shares its shareholders hold", "shareClasses", k, "issuedShares");
                }
            }
        }
    }
}
