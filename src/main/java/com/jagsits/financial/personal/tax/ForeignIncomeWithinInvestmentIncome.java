package com.jagsits.financial.personal.tax;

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
 * Foreign non-business income is part of line 12100, so not more than it (T2209). Reported on the foreign income.
 */
@Documented
@Constraint(validatedBy = ForeignIncomeWithinInvestmentIncome.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ForeignIncomeWithinInvestmentIncome {

    String message() default "must not be more than interestAndInvestmentIncome, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ForeignIncomeWithinInvestmentIncome, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || person.getForeignNonBusinessIncome() == null
                    || person.getInterestAndInvestmentIncome() == null
                    || !person.getForeignNonBusinessIncome().isGreaterThan(person.getInterestAndInvestmentIncome())) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "foreignNonBusinessIncome");
            return false;
        }
    }
}
