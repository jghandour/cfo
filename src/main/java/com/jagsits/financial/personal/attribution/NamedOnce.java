package com.jagsits.financial.personal.attribution;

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
import java.util.HashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Through a trust, each property is named once among the trust's, and each of its parts once among its incomes or
 * losses and once among its capital gains or losses: the response's keys. Reported on the name given again.
 */
@Documented
@Constraint(validatedBy = NamedOnce.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface NamedOnce {

    /** Unused: each violation carries its own. */
    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NamedOnce, SpousalAttributionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SpousalAttributionRequest request, ConstraintValidatorContext context) {
            var trust = request == null ? null : request.findTrust().orElse(null);
            var property = trust == null ? null : trust.getLentOrTransferredProperty();
            if (property == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var names = new HashSet<String>();
            for (int i = 0; i < property.size(); i++) {
                var p = property.get(i);
                if (p == null) {
                    continue;
                }
                if (p.getProperty() != null && !names.add(p.getProperty())) {
                    violations.at("names a property twice", "trust", "lentOrTransferredProperty", i, "property");
                }
                parts(p.getIncomesOrLosses(), "incomesOrLosses", i, violations);
                parts(p.getCapitalGainsOrLosses(), "capitalGainsOrLosses", i, violations);
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void parts(
                @Nullable List<SpousalAttributionRequest.IncomeOrLoss> parts,
                String list,
                int i,
                Violations violations) {
            if (parts == null) {
                return;
            }
            var names = new HashSet<String>();
            for (int j = 0; j < parts.size(); j++) {
                var part = parts.get(j);
                if (part != null && part.getName() != null && !names.add(part.getName())) {
                    violations.at("names a part twice", "trust", "lentOrTransferredProperty", i, list, j, "name");
                }
            }
        }
    }
}
