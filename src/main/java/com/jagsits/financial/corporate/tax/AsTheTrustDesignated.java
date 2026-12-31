package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A dividend designated to it by a trust is taken as the trust designated it: taxable dividends alone, s. 104(19)
 * designating "a portion of a taxable dividend received by a trust" (a capital dividend the trust pays out is no
 * dividend the corporation received: s. 104(20)'s designation is for other purposes than s. 83(2) and the CDA), and no
 * parts by the payer's dividends, the payer's separate dividends being already among what the trust received.
 */
@Documented
@Constraint(validatedBy = AsTheTrustDesignated.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AsTheTrustDesignated {

    String message() default Validator.BY_DAY;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AsTheTrustDesignated, TaxableDividendReceived> {

        static final String CAPITAL = "must be nil: a trust designates taxable dividends only (s. 104(19)); a capital"
                + " dividend it pays out is no dividend received";

        static final String BY_DAY = "must be left out of a dividend designated by a trust: taken as the trust"
                + " designated it, the payer's separate dividends already among it";

        @Override
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TaxableDividendReceived received, ConstraintValidatorContext context) {
            if (received == null || received.findDesignatedByTrustId().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (received.getDividends() != null
                    && received.getDividends().capital() != null
                    && received.getDividends().capital().isPositive()) {
                violations.at(CAPITAL, "dividends", "capital");
            }
            if (received.getCapitalDividends() != null
                    && !received.getCapitalDividends().isEmpty()) {
                violations.at(BY_DAY, "capitalDividends");
            }
            if (received.getEligibleDividends() != null
                    && !received.getEligibleDividends().isEmpty()) {
                violations.at(BY_DAY, "eligibleDividends");
            }
            return violations.none();
        }
    }
}
