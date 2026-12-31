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

/** A dividend received's payer shareholdings are its payer's. Reported on their corporationId. */
@Documented
@Constraint(validatedBy = PayerShareholdingsOfThePayer.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PayerShareholdingsOfThePayer {

    String message() default "must be the dividend's fromCorporationId";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PayerShareholdingsOfThePayer, TaxableDividendReceived> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TaxableDividendReceived received, ConstraintValidatorContext context) {
            if (received == null || received.getFromCorporationId() == null) {
                return true;
            }
            var held = received.findPayerShareholdings();
            if (held.isEmpty()
                    || held.get().getCorporationId() == null
                    || held.get().getCorporationId().equals(received.getFromCorporationId())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .at(context.getDefaultConstraintMessageTemplate(), "payerShareholdings", "corporationId");
            return false;
        }
    }
}
