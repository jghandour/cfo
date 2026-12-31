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

/**
 * The plan's corporations don't receive one another's dividends in a circle through trusts, as holders or a trust's
 * corporate beneficiaries over every day's holdings (DividendsThroughTrusts; the owner's decision 3): the corporations'
 * year runs payers first, so a beneficiary's receipts never move its payers' figures of the year.
 */
@Documented
@Constraint(validatedBy = TrustPaymentsNotCircular.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface TrustPaymentsNotCircular {

    String message() default "corporations can't receive each other's dividends in a circle through trusts";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TrustPaymentsNotCircular, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.corporationsReceiveInACircleThroughTrusts()) {
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "trusts");
                return false;
            }
            return true;
        }
    }
}
