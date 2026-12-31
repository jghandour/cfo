package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Its s. 20(12) deduction (Schedule 1 line 407, taken at the dollar) is "any amount that the taxpayer claims that does
 * not exceed the non-business-income tax paid ... in respect of that income": at most the foreign tax paid, and nil
 * with no foreign income.
 */
@Documented
@Constraint(validatedBy = ForeignTaxDeductionWithinTaxPaid.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ForeignTaxDeductionWithinTaxPaid {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ForeignTaxDeductionWithinTaxPaid, CorporateTaxYear> {

        static final String MESSAGE =
                "must be at most the foreign non-business tax paid on the foreign income from property";

        @Override
        public boolean isValid(CorporateTaxYear c, ConstraintValidatorContext context) {
            var refused = refused(c, context.getDefaultConstraintMessageTemplate());
            if (refused.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            refused.forEach(violations::at);
            return false;
        }

        /** What the rule refuses of the year, on its path from the year. */
        @SuppressWarnings("ConstantValue")
        static List<ValidationError> refused(@Nullable CorporateTaxYear c, String message) {
            if (c == null || c.getClaims() == null || c.getInvestmentIncome() == null) {
                return List.of();
            }
            var claimed = c.getClaims().findForeignNonBusinessIncomeTaxDeducted();
            var income = c.getInvestmentIncome();
            if (claimed.isEmpty()
                    || income.getForeignNonBusinessIncome() == null
                    || income.getForeignNonBusinessTaxPaid() == null) {
                return List.of();
            }
            // Line 407 is a dollar line: a claim typed with cents is judged at the dollar it's taken at (docs/api.md).
            if (!claimed.get().roundedToDollar().isGreaterThan(c.foreignTaxDeductible())) {
                return List.of();
            }
            return List.of(ValidationError.of("claims.foreignNonBusinessIncomeTaxDeducted", message));
        }
    }
}
