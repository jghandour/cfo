package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;
import static org.apache.commons.lang3.ObjectUtils.allNotNull;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * The corporations are wound up within the last estate's first three taxation years (getLastEstatesThirdTaxationYearEnds):
 * the plan's corporationsWoundUpDaysAfterLastDeath, counted from the last death, no later than its third year's end.
 */
@Documented
@Constraint(validatedBy = WindsUpInTheEstatesFirstThreeYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface WindsUpInTheEstatesFirstThreeYears {

    String message() default
            "must be within the estate's first three taxation years: by the day before the last"
                    + " death's third anniversary";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WindsUpInTheEstatesFirstThreeYears, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()
                    || request.getCorporationsWoundUpDaysAfterLastDeath() == null
                    || isEmpty(request.getPeople())
                    || request.getTaxpayers().isEmpty()
                    || !request.getTaxpayers().stream().allMatch(Validator::isComplete)) {
                return true;
            }
            if (!request.getCorporationsWoundUp().isAfter(request.getLastEstatesThirdTaxationYearEnds())) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "corporationsWoundUpDaysAfterLastDeath");
            return false;
        }

        private static boolean isComplete(@Nullable Taxpayer person) {
            return person != null
                    && allNotNull(person.getBirthDate(), person.getRetirementDate(), person.getLifeExpectancy());
        }
    }
}
