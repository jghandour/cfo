package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Each entry in {@code fromAssociatedCorporations} names another corporation it is associated with in the year (s.
 * 129(6)): either another member in the same non-empty {@code associatedGroup}, or a payer outside the request where
 * the corporation's group carries {@code outsideAssociates}.
 */
@Documented
@Constraint(validatedBy = AssociatedPayers.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AssociatedPayers {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AssociatedPayers, CorporateTaxRequest> {

        static final String MESSAGE = "must be a corporation it's associated with in the year (s. 129(6))";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable CorporateTaxRequest request, ConstraintValidatorContext context) {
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
            var byId = new HashMap<CorporationId, CorporateTaxYear>();
            var groupsWithOutside = new HashSet<String>();
            for (var c : corporations) {
                if (c == null) {
                    continue;
                }
                if (c.getId() != null) {
                    byId.putIfAbsent(c.getId(), c);
                }
                String group = c.getAssociatedGroup();
                if (group != null
                        && !group.isBlank()
                        && c.findOutsideAssociates().isPresent()) {
                    groupsWithOutside.add(group);
                }
            }
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getFromAssociatedCorporations() == null) {
                    continue;
                }
                String group = c.getAssociatedGroup();
                var rows = c.getFromAssociatedCorporations();
                for (int j = 0; j < rows.size(); j++) {
                    var row = rows.get(j);
                    var payerId = row == null ? null : row.getPayerId();
                    if (payerId == null
                            || payerId.value() == null
                            || payerId.value().isBlank()) {
                        continue;
                    }
                    if (!associatedPayer(c, group, payerId, byId, groupsWithOutside)) {
                        violations.at(message, "corporations", i, "fromAssociatedCorporations", j, "payerId");
                    }
                }
            }
        }

        private static boolean associatedPayer(
                CorporateTaxYear c,
                @Nullable String group,
                CorporationId payerId,
                Map<CorporationId, CorporateTaxYear> byId,
                Set<String> groupsWithOutside) {
            if (group == null || group.isBlank() || payerId.equals(c.getId())) {
                return false;
            }
            var payer = byId.get(payerId);
            if (payer != null) {
                return group.equals(payer.getAssociatedGroup());
            }
            return groupsWithOutside.contains(group);
        }
    }
}
