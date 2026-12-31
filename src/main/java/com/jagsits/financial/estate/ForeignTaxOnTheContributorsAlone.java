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
 * The foreign tax on a beneficiary's foreign income is the trust's, designated with it in proportion (s. 104(22)); only
 * what s. 75(2) makes a contributor's carries its own: a foreignTaxPaid only on an allocation that is
 * deemedIncomeOfThePerson. Reported on foreignTaxPaid.
 */
@Documented
@Constraint(validatedBy = ForeignTaxOnTheContributorsAlone.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ForeignTaxOnTheContributorsAlone {

    String message() default "must be 0 but on an allocation that is deemedIncomeOfThePerson (s. 75(2))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ForeignTaxOnTheContributorsAlone, Allocation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Allocation allocation, ConstraintValidatorContext context) {
            if (allocation == null
                    || allocation.getForeignTaxPaid() == null
                    || allocation.getForeignTaxPaid().isZero()
                    || allocation.isDeemedIncomeOfThePerson()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "foreignTaxPaid");
            return false;
        }
    }
}
