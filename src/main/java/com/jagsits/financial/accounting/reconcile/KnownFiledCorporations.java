package com.jagsits.financial.accounting.reconcile;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Every corporation id in {@code filed} must match a corporation in {@code taxReturn.corporations}. */
@Documented
@Constraint(validatedBy = KnownFiledCorporations.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownFiledCorporations {

    String message() default "unknown corporation id in filed";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownFiledCorporations, ReconcileRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable ReconcileRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getTaxReturn() == null
                    || request.getFiled() == null
                    || request.getFiled().isEmpty()) {
                return true;
            }
            var corporations = request.getTaxReturn().getCorporations();
            if (corporations == null || corporations.isEmpty()) {
                return true;
            }
            Set<CorporationId> known = corporations.stream()
                    .filter(c -> c != null && c.getId() != null)
                    .map(CorporateTaxYear::getId)
                    .collect(Collectors.toSet());
            var violations = new Violations(context);
            for (var id : request.getFiled().keySet()) {
                if (!known.contains(id)) {
                    violations.at(
                            "must match a corporation in taxReturn.corporations", "filed", Violations.key(id.value()));
                }
            }
            return violations.none();
        }
    }
}
