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
import java.util.stream.Stream;

/**
 * A trust allocates no loss (s. 104(6) deducts only income paid out) but what s. 75(2) makes a contributor's, reported
 * "in brackets in the appropriate box on a separate T3 slip" (T4013, Exceptions and limits to income allocations): a
 * negative capitalGains only on an allocation that is deemedIncomeOfThePerson, with nothing else. Reported on
 * capitalGains.
 */
@Documented
@Constraint(validatedBy = ContributorsLossOnASlipOfItsOwn.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ContributorsLossOnASlipOfItsOwn {

    String message() default
            "must not be negative but on an allocation that is deemedIncomeOfThePerson (s. 75(2)) with nothing else";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ContributorsLossOnASlipOfItsOwn, Allocation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Allocation allocation, ConstraintValidatorContext context) {
            if (allocation == null
                    || allocation.getCapitalGains() == null
                    || !allocation.getCapitalGains().isNegative()) {
                return true;
            }
            boolean alone = Stream.of(
                            allocation.getEligibleDividends(),
                            allocation.getNonEligibleDividends(),
                            allocation.getOtherIncome(),
                            allocation.getForeignIncome(),
                            allocation.getForeignTaxPaid())
                    .allMatch(amount -> amount == null || amount.isZero());
            if (allocation.isDeemedIncomeOfThePerson() && alone) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "capitalGains");
            return false;
        }
    }
}
