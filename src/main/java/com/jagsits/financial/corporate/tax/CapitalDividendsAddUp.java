package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** A dividend received's capital dividends by day, given, add up to its capital dividends. Reported on them. */
@Documented
@Constraint(validatedBy = CapitalDividendsAddUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CapitalDividendsAddUp {

    String message() default "must add up to dividends.capital";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CapitalDividendsAddUp, TaxableDividendReceived> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TaxableDividendReceived received, ConstraintValidatorContext context) {
            if (received == null
                    || received.getDividends() == null
                    || received.getCapitalDividends() == null
                    || received.getCapitalDividends().isEmpty()
                    || received.getCapitalDividends().stream().anyMatch(d -> d == null || d.getAmount() == null)) {
                return true;
            }
            Money total = received.getCapitalDividends().stream()
                    .map(CapitalDividendReceived::getAmount)
                    .collect(Money.summing());
            if (total.compareTo(received.getDividends().capital()) == 0) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "capitalDividends");
            return false;
        }
    }
}
