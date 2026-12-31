package com.jagsits.financial.planning.investment;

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
 * {@link SummaryHoldings#findInvestmentType()} describes the invested portion; cash belongs in {@code cashBalance} or
 * as a {@link Investment.Type#CASH} holding in {@link ListedHoldings}.
 */
@Documented
@Constraint(validatedBy = ValidSummaryInvestmentType.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidSummaryInvestmentType {

    String CASH_NOT_ALLOWED = "use cashBalance for cash in summary holdings";

    String message() default CASH_NOT_ALLOWED;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidSummaryInvestmentType, SummaryHoldings> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SummaryHoldings summary, ConstraintValidatorContext context) {
            if (summary == null
                    || summary.findInvestmentType()
                            .filter(Investment.Type.CASH::equals)
                            .isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(CASH_NOT_ALLOWED, "investmentType");
            return violations.none();
        }
    }
}
