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
import java.util.List;
import java.util.Objects;

/**
 * A subsidiary distributing all it has on the winding-up ({@code distributedOnWindingUp}) doesn't also distribute its
 * property to its parent. Whether the parent is one its shares give is refused once the request is valid
 * (ParentsOfTheWindUps).
 */
@Documented
@Constraint(validatedBy = WoundUpIntoItsParent.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WoundUpIntoItsParent {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WoundUpIntoItsParent, CorporateTaxRequest> {

        static final String MESSAGE = "must be false: the subsidiary distributes what it sold its property for";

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
            var windUps = new HashMap<CorporationId, WindUpYear>();
            corporations.stream()
                    .filter(Objects::nonNull)
                    .forEach(c -> c.findWindUp().ifPresent(w -> windUps.put(c.getId(), w)));
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                var subsidiaries = c == null
                        ? List.<Subsidiary>of()
                        : c.findWindUp().map(WindUpYear::getSubsidiaries).orElse(List.of());
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var subsidiary = subsidiaries.get(j);
                    if (subsidiary == null || subsidiary.getCorporationId() == null) {
                        continue;
                    }
                    var windUp = windUps.get(subsidiary.getCorporationId());
                    if (windUp != null && windUp.isDistributedOnWindingUp() && subsidiary.isPropertyDistributed()) {
                        violations.at(message, "corporations", i, "windUp", "subsidiaries", j, "propertyDistributed");
                    }
                }
            }
        }
    }
}
