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

/** A dividend received's eligible dividends by day, given, add up to its eligible dividends. Reported on them. */
@Documented
@Constraint(validatedBy = EligibleDividendsAddUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EligibleDividendsAddUp {

    String message() default "must add up to dividends.eligible";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EligibleDividendsAddUp, TaxableDividendReceived> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TaxableDividendReceived received, ConstraintValidatorContext context) {
            if (received == null
                    || received.getDividends() == null
                    || received.getEligibleDividends() == null
                    || received.getEligibleDividends().isEmpty()
                    || received.getEligibleDividends().stream().anyMatch(d -> d == null || d.getAmount() == null)) {
                return true;
            }
            Money total = received.getEligibleDividends().stream()
                    .map(EligibleDividendReceived::getAmount)
                    .collect(Money.summing());
            if (total.compareTo(received.getDividends().eligible()) == 0) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "eligibleDividends");
            return false;
        }
    }
}
