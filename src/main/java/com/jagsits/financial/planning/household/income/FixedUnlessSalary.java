package com.jagsits.financial.planning.household.income;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.common.PlanAmount;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = FixedUnlessSalary.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface FixedUnlessSalary {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<FixedUnlessSalary, Income> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Income income, ConstraintValidatorContext context) {
            if (income == null
                    || income.followsLimits()
                    || income.findGivenAmount()
                            .map(amount -> amount.getClass() == PlanAmount.Fixed.class)
                            .orElse(true)) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "amount", "_type");
            return false;
        }
    }
}
