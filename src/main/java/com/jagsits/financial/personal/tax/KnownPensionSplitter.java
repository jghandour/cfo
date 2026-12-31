package com.jagsits.financial.personal.tax;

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
import java.util.Objects;

/**
 * A fixed pension split's giver is a person in the request. Reported on policy.pensionSplit.pensionerId.
 */
@Documented
@Constraint(validatedBy = KnownPensionSplitter.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownPensionSplitter {

    String message() default "must name a person in the request";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownPensionSplitter, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPeople() == null
                    || request.getPolicy() == null
                    || request.getPolicy().getPensionSplit() == null) {
                return true;
            }
            var pensionerId = request.getPolicy().getPensionSplit().findPensionerId();
            if (pensionerId.isEmpty()
                    || request.getPeople().stream()
                            .filter(Objects::nonNull)
                            .anyMatch(p -> pensionerId.get().equals(p.getId()))) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "policy", "pensionSplit", "pensionerId");
            return false;
        }
    }
}
