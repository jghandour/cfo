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

/** A subsidiary's shareholdings are its own. Reported on their corporationId. */
@Documented
@Constraint(validatedBy = ShareholdingsOfTheSubsidiary.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ShareholdingsOfTheSubsidiary {

    String message() default "must be the subsidiary's corporationId";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ShareholdingsOfTheSubsidiary, Subsidiary> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Subsidiary subsidiary, ConstraintValidatorContext context) {
            if (subsidiary == null || subsidiary.getCorporationId() == null) {
                return true;
            }
            var held = subsidiary.findShareholdings();
            if (held.isEmpty()
                    || held.get().getCorporationId() == null
                    || held.get().getCorporationId().equals(subsidiary.getCorporationId())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "shareholdings", "corporationId");
            return false;
        }
    }
}
