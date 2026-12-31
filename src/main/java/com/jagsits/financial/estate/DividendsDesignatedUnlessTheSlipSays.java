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
 * Dividends paid but not designated (dividendsDesignated false) only where nothing else says what's designated: a given
 * slip designates by its boxes, and what s. 75(2) makes a contributor's is designated to no one (T4013). Reported on
 * dividendsDesignated.
 */
@Documented
@Constraint(validatedBy = DividendsDesignatedUnlessTheSlipSays.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DividendsDesignatedUnlessTheSlipSays {

    String message() default "must be left out where the slip is given (its boxes designate)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DividendsDesignatedUnlessTheSlipSays, Allocation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Allocation allocation, ConstraintValidatorContext context) {
            if (allocation == null || allocation.isDividendsDesignated()) {
                return true;
            }
            String message;
            if (allocation.getSlip() != null) {
                message = context.getDefaultConstraintMessageTemplate();
            } else if (allocation.isDeemedIncomeOfThePerson()) {
                message = "must be left out on an allocation that is deemedIncomeOfThePerson (s. 75(2): designated to"
                        + " no one)";
            } else {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, "dividendsDesignated");
            return false;
        }
    }
}
