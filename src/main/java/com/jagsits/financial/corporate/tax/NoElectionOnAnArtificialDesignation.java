package com.jagsits.financial.corporate.tax;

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

/**
 * A designation made to raise the pool artificially (s. 89(1) "excessive eligible dividend designation" (c)) is one s.
 * 185.1(2)'s election doesn't reach ("not described in paragraph (1)(b)"), so neither its claims nor line 180 is given.
 */
@Documented
@Constraint(validatedBy = NoElectionOnAnArtificialDesignation.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface NoElectionOnAnArtificialDesignation {

    String message() default
            "must be left out: no election under subsection 185.1(2) is made on a designation that"
                    + " artificialEligibleDesignation describes";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NoElectionOnAnArtificialDesignation, CorporateTaxYear> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxYear c, ConstraintValidatorContext context) {
            if (c == null || !c.isArtificialEligibleDesignation()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (c.getExcessiveDesignationClaims() != null
                    && !c.getExcessiveDesignationClaims().isEmpty()) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "excessiveDesignationClaims");
            }
            if (c.getExcessiveDesignationElected() != null
                    && c.getExcessiveDesignationElected().isPositive()) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "excessiveDesignationElected");
            }
            return violations.none();
        }
    }
}
