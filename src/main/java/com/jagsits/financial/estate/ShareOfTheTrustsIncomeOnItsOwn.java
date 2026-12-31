package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A share of the trust's income (incomeOfTheTrust, s. 104(13.1) A) only on an allocation of the trust's own income:
 * what s. 75(2) makes a contributor's is no s. 104(13) amount, so no designation is shared by it. Reported on
 * incomeOfTheTrust.
 */
@Documented
@Constraint(validatedBy = ShareOfTheTrustsIncomeOnItsOwn.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ShareOfTheTrustsIncomeOnItsOwn {

    String message() default "must be left out on an allocation that is deemedIncomeOfThePerson (s. 75(2))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ShareOfTheTrustsIncomeOnItsOwn, Allocation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Allocation allocation, ConstraintValidatorContext context) {
            if (allocation == null
                    || allocation.getIncomeOfTheTrust() == null
                    || !allocation.isDeemedIncomeOfThePerson()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "incomeOfTheTrust");
            return false;
        }
    }
}
