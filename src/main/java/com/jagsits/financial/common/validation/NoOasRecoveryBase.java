package com.jagsits.financial.common.validation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.InstalmentBases;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A trust's instalment bases have no Part I.2 base: s. 180.2 taxes the OAS pension a trust never receives (a Part X.5
 * base it may have: s. 204.94(2)'s B taxes any person whose income includes an accumulated income payment). Reported on
 * partI2.
 */
@Documented
@Constraint(validatedBy = NoOasRecoveryBase.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface NoOasRecoveryBase {

    String message() default "must be nil: a trust receives no OAS pension, so owes no Part I.2 tax (ITA s. 180.2)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<NoOasRecoveryBase, InstalmentBases> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(InstalmentBases bases, ConstraintValidatorContext context) {
            if (bases == null || bases.getPartI2() == null || !bases.getPartI2().isPositive()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "partI2");
            return false;
        }
    }
}
