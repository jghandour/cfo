package com.jagsits.financial.personal.tosi;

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
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Each dividend, and each part of one derived from a business, names a corporation of the request. */
@Documented
@Constraint(validatedBy = KnownCorporations.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownCorporations {

    String message() default "must name a corporation of the request";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownCorporations, TosiRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TosiRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null || request.getDividends() == null) {
                return true;
            }
            Set<CorporationId> known = request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .map(TosiRequest.Corporation::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            String message = context.getDefaultConstraintMessageTemplate();
            var dividends = request.getDividends();
            for (int k = 0; k < dividends.size(); k++) {
                var dividend = dividends.get(k);
                if (dividend != null
                        && dividend.getCorporationId() != null
                        && !known.contains(dividend.getCorporationId())) {
                    violations.at(message, "dividends", k, "corporationId");
                }
                var parts = dividend == null ? null : dividend.getDerivedFrom();
                for (int j = 0; parts != null && j < parts.size(); j++) {
                    var part = parts.get(j);
                    if (part != null && part.getCorporationId() != null && !known.contains(part.getCorporationId())) {
                        violations.at(message, "dividends", k, "derivedFrom", j, "corporationId");
                    }
                }
            }
            return violations.none();
        }
    }
}
