package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;

/**
 * A preferred class's specifiedClassTerms.issueDate is one the prescribed rates are stored for: s. 256(1.1)(d) caps
 * the dividend at the rate when the shares were issued, and CRA publishes the rates from 2006
 * (reference/tax/prescribed-rates.json). Reported on corporations[i].shareClasses[j].specifiedClassTerms.issueDate. A
 * freeze's frozen shares are issued on the freeze's day (s. 86, Corporation.Freeze.frozenClass), which ValidFreezes
 * keeps from the plan's start, a year the rates are stored for.
 */
@Documented
@Constraint(validatedBy = SpecifiedClassesIssuedWithPrescribedRate.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface SpecifiedClassesIssuedWithPrescribedRate {

    String message() default "must be on or after the first prescribed rate stored";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<SpecifiedClassesIssuedWithPrescribedRate, ProjectionRequest> {

        private final Undated<PrescribedRates> rates;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var first = rates.file().firstDay();
            var violations = new Violations(context);
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getShareClasses() == null) {
                    continue;
                }
                var classes = c.getShareClasses();
                for (int j = 0; j < classes.size(); j++) {
                    if (!(classes.get(j) instanceof Corporation.ShareClass.Preferred preferred)) {
                        continue;
                    }
                    var issued = preferred
                            .findSpecifiedClassTerms()
                            .map(Corporation.SpecifiedClassTerms::getIssueDate)
                            .orElse(null);
                    if (issued != null && issued.isBefore(first)) {
                        violations
                                .parameter("first", first)
                                .at(
                                        "must be on or after {first}: the prescribed rates CRA publishes start then"
                                                + " (s. 256(1.1)(d))",
                                        "corporations",
                                        i,
                                        "shareClasses",
                                        j,
                                        "specifiedClassTerms",
                                        "issueDate");
                    }
                }
            }
            return violations.none();
        }
    }
}
