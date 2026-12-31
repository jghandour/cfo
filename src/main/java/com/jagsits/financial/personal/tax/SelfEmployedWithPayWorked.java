package com.jagsits.financial.personal.tax;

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

/**
 * A person with businesses and employment income, employmentIncome or salary owed at death
 * (employmentIncomeOwedAtDeath, employment income all the same), has their CPP worked out from it: Schedule 8 Part 5
 * reads the T4s' pensionable earnings and the contributions deducted (boxes 26, 16 and 16A, its Part 3 lines 1, 8 and
 * 21), which payDeductions (lines 30800, 22215 and 31200 as claimed) doesn't give. Reported on payDeductions.
 */
@Documented
@Constraint(validatedBy = SelfEmployedWithPayWorked.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SelfEmployedWithPayWorked {

    String message() default
            "must be null with businesses and employmentIncome: Schedule 8 Part 5 reads the T4s' boxes 16, 16A and 26";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SelfEmployedWithPayWorked, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null || person.findPayDeductions().isEmpty()) {
                return true;
            }
            if (person.getT4Slips() != null && !person.getT4Slips().isEmpty()) {
                context.disableDefaultConstraintViolation();
                new Violations(context).at("must be null when t4Slips are given", "payDeductions");
                return false;
            }
            if (person.getBusinesses() == null
                    || person.getBusinesses().isEmpty()
                    || !(positive(person.getEmploymentIncome()) || positive(person.getEmploymentIncomeOwedAtDeath()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "payDeductions");
            return false;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean positive(Money amount) {
            return amount != null && amount.isPositive();
        }
    }
}
