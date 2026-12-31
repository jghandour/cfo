package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The {@code fromAssociatedCorporations} deductible portions may not exceed the corporation's Canadian interest
 * ({@code investmentIncome.interest} plus T5 box 13), and its {@code expenses} may not exceed
 * {@code investmentIncome.expenses} (ITA s. 129(6)(a)).
 */
@Documented
@Constraint(validatedBy = WithinItsInterest.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WithinItsInterest {

    String message() default Validator.PORTIONS_MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WithinItsInterest, CorporateTaxYear> {

        static final String PORTIONS_MESSAGE =
                "deductible portions must be at most investmentIncome.interest plus T5 slip interest";
        static final String EXPENSES_MESSAGE = "expenses must be at most investmentIncome.expenses";

        @Override
        public boolean isValid(@Nullable CorporateTaxYear c, ConstraintValidatorContext context) {
            var refused = refused(c);
            if (refused.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            refused.forEach(violations::at);
            return false;
        }

        @SuppressWarnings("ConstantValue")
        static List<ValidationError> refused(@Nullable CorporateTaxYear c) {
            if (c == null || c.getInvestmentIncome() == null || c.getFromAssociatedCorporations() == null) {
                return List.of();
            }
            var rows = c.getFromAssociatedCorporations();
            if (rows.isEmpty()) {
                return List.of();
            }
            var income = c.getInvestmentIncome();
            if (income.getInterest() == null || income.getExpenses() == null) {
                return List.of();
            }
            Money totalInterest = income.getInterest().plus(slipInterest(c));
            Money portions = Money.ZERO;
            Money expenses = Money.ZERO;
            for (var row : rows) {
                if (row == null) {
                    continue;
                }
                if (row.getDeductiblePortion() != null) {
                    portions = portions.plus(row.getDeductiblePortion());
                }
                if (row.getExpenses() != null) {
                    expenses = expenses.plus(row.getExpenses());
                }
            }
            var errors = new ArrayList<ValidationError>();
            if (portions.isGreaterThan(totalInterest)) {
                errors.add(ValidationError.of("fromAssociatedCorporations", PORTIONS_MESSAGE));
            }
            if (expenses.isGreaterThan(income.getExpenses())) {
                errors.add(ValidationError.of("fromAssociatedCorporations", EXPENSES_MESSAGE));
            }
            return errors;
        }

        @SuppressWarnings("ConstantValue")
        private static Money slipInterest(CorporateTaxYear c) {
            var slips = c.getT5Slips();
            if (slips == null) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (var slip : slips) {
                if (slip != null && slip.getInterest() != null) {
                    total = total.plus(slip.getInterest());
                }
            }
            return total;
        }
    }
}
