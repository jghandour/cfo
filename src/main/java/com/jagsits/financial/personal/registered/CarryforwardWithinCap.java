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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * An FHSA carryforward given, the year's, the preceding year's and the participation room's, at most the maximum (s.
 * 146.6(1) "FHSA carryforward" (a), the rules' maxCarryforward).
 */
@Documented
@Constraint(validatedBy = CarryforwardWithinCap.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CarryforwardWithinCap {

    String message() default "must be at most the FHSA carryforward's maximum";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<CarryforwardWithinCap, FhsaRequest> {

        private final FhsaRules rules;

        @Override
        public boolean isValid(@Nullable FhsaRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Money cap = rules.maxCarryforward();
            within(violations, cap, "fhsaCarryforward", request.getFhsaCarryforward());
            within(violations, cap, "priorYearCarryforward", request.getPriorYearCarryforward());
            within(
                    violations,
                    cap,
                    "participationRoomCarryforward",
                    request.findParticipationRoomCarryforward().orElse(null));
            return violations.none();
        }

        private static void within(Violations violations, Money cap, String field, @Nullable Money carryforward) {
            if (carryforward != null && carryforward.isGreaterThan(cap)) {
                violations.parameter("cap", "$" + cap.inWholeDollars()).at("must be at most {cap}", field);
            }
        }
    }
}
