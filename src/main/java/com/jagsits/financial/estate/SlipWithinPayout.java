package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;

/**
 * A slip reports of the payout only what it is: each designation's box at most the payout of its kind (s. 104(19),
 * (21), (22): "part of the amount that, because of paragraph (13)(a) ... was included"); none on what s. 75(2) makes a
 * contributor's, no s. 104(13) inclusion. Reported on each box. Box 26's bound reads the year's inclusion rate, so the
 * return refuses it (docs/model/estate-tax.md, Readings).
 */
@Documented
@Constraint(validatedBy = SlipWithinPayout.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SlipWithinPayout {

    String message() default "must not be more than the allocation's payout of its kind";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SlipWithinPayout, Allocation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Allocation allocation, ConstraintValidatorContext context) {
            var slip = allocation == null ? null : allocation.getSlip();
            if (slip == null || anyNull(allocation, slip)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            if (allocation.isDeemedIncomeOfThePerson()) {
                new Violations(context)
                        .at("must be left out on an allocation that is deemedIncomeOfThePerson (s. 75(2))", "slip");
                return false;
            }
            var past = new ArrayList<String>();
            check(past, "capitalGains", slip.getCapitalGains(), allocation.getCapitalGains());
            check(past, "eligibleDividends", slip.getEligibleDividends(), allocation.getEligibleDividends());
            check(past, "nonEligibleDividends", slip.getNonEligibleDividends(), allocation.getNonEligibleDividends());
            check(past, "foreignIncome", slip.getForeignIncome(), allocation.getForeignIncome());
            past.forEach(box -> new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "slip", box));
            return past.isEmpty();
        }

        private static void check(List<String> past, String box, Money reported, Money paid) {
            if (reported.isGreaterThan(paid)) {
                past.add(box);
            }
        }

        private static boolean anyNull(Allocation allocation, EstateIncomeTaxRequest.Slip slip) {
            return allocation.getCapitalGains() == null
                    || allocation.getEligibleDividends() == null
                    || allocation.getNonEligibleDividends() == null
                    || allocation.getOtherIncome() == null
                    || allocation.getForeignIncome() == null
                    || slip.getCapitalGains() == null
                    || slip.getEligibleDividends() == null
                    || slip.getNonEligibleDividends() == null
                    || slip.getOtherIncome() == null
                    || slip.getForeignIncome() == null;
        }
    }
}
