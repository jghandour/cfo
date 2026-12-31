package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;

/**
 * Each trust's opening minimum tax carryover (s. 120.2(1)(a): of "taxation years immediately preceding") is of
 * taxation years of the trust's before the plan's first year: none before the year it was created in, its first
 * (s. 249(1)(c)), where the carryover would be dropped unsaid. Reported on
 * {@code trusts[i].opening.minimumTaxCarryover}.
 */
@Documented
@Constraint(validatedBy = OpeningTrustMinimumTaxYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OpeningTrustMinimumTaxYears {

    String message() default
            "must give taxation years of the trust's before the plan's first year: none before the year it was created";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OpeningTrustMinimumTaxYears, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            Year first = Year.from(request.getStartDate());
            var trusts = request.getTrusts();
            for (int i = 0; i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust == null || trust.getOpening() == null) {
                    continue;
                }
                var carryover = trust.getOpening().getMinimumTaxCarryover();
                var created = trust.getCreated();
                if (carryover != null
                        && !carryover.keySet().stream()
                                .allMatch(carryYear -> carryYear.isBefore(first)
                                        && (created == null || !carryYear.isBefore(Year.from(created))))) {
                    violations.at(violations.defaultMessage(), "trusts", i, "opening", "minimumTaxCarryover");
                }
            }
            return violations.none();
        }
    }
}
