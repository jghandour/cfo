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

@Documented
@Constraint(validatedBy = ValidSpousalContributors.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidSpousalContributors {

    String message() default "invalid spousal RRSP contributor";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidSpousalContributors, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var accounts = request.getAccounts();
            for (int i = 0; i < accounts.size(); i++) {
                var a = accounts.get(i);
                var contributor = a.findAttributedTo();
                if (contributor.isPresent()) {
                    if (request.findTaxpayer(contributor.get()).isEmpty()) {
                        violations.at("must be a person id", "accounts", i, "contributorId");
                    } else if (a.findOwnerId().filter(contributor.get()::equals).isPresent()) {
                        violations.at("must be the owner's spouse, not the owner", "accounts", i, "contributorId");
                    }
                }
            }
            return violations.none();
        }
    }
}
