package com.jagsits.financial.planning.simulation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.stress.StressCase;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A case that names a person (LONGER_LIFE, EARLY_DEATH) names a taxpayer in the plan: it would otherwise run the plan
 * unchanged and report it as the case.
 */
@Documented
@Constraint(validatedBy = KnownCasePeople.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownCasePeople {

    String message() default "must name a taxpayer in the plan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    interface Stressed {

        @Nullable
        ProjectionRequest getPlan();

        Map<String, List<StressCase>> stressCasesByField();
    }

    class Validator implements ConstraintValidator<KnownCasePeople, Stressed> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Stressed request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPlan() == null
                    || request.getPlan().getPeople() == null) {
                return true;
            }
            var plan = request.getPlan();
            var violations = new Violations(context);
            for (var field : request.stressCasesByField().entrySet()) {
                var cases = field.getValue();
                for (int i = 0; i < cases.size(); i++) {
                    var stressCase = cases.get(i);
                    if (stressCase != null
                            && stressCase
                                    .findPersonId()
                                    .filter(id -> plan.findTaxpayer(id).isEmpty())
                                    .isPresent()) {
                        violations.at(violations.defaultMessage(), field.getKey(), i, "personId");
                    }
                }
            }
            return violations.none();
        }
    }
}
