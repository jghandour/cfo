package com.jagsits.financial.planning.corporation.model;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

@Documented
@Constraint(validatedBy = ValidPoolDividends.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidPoolDividends {

    String message() default "must be {type}, the type its pool pays";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidPoolDividends, Corporation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Corporation corporation, ConstraintValidatorContext context) {
            if (corporation == null || corporation.getDividends() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            boolean valid = true;
            var dividends = corporation.getDividends();
            for (int i = 0; i < dividends.size(); i++) {
                var dividend = dividends.get(i);
                var pool = dividend == null || dividend.getAmount() == null
                        ? null
                        : dividend.getAmount().findPool().orElse(null);
                if (pool == null) {
                    continue;
                }
                var type = pool.type();
                if (dividend.getType() != null && dividend.getType() != type) {
                    valid = false;
                    hibernate
                            .addMessageParameter("type", type.name())
                            .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                            .addPropertyNode("dividends")
                            .addPropertyNode("type")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                }
            }
            return valid;
        }
    }
}
