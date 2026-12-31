package com.jagsits.financial.payroll;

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
 * What the year's earlier bonuses bore is part of the year to date's deductions: their base and first additional CPP no
 * more than its CPP (T4127's D), their EI premiums no more than its EI (D1), and what was deducted of each no more than
 * what they required (given, else D or D1). Reported on the bonuses' field.
 */
@Documented
@Constraint(validatedBy = BonusesDeductedWithinYearToDate.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface BonusesDeductedWithinYearToDate {

    String message() default "must not be more than the year to date's deductions";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BonusesDeductedWithinYearToDate, PayPeriodRequest.YearToDate> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest.YearToDate toDate, ConstraintValidatorContext context) {
            if (toDate == null) {
                return true;
            }
            boolean cpp =
                    toDate.findBonusesCpp().map(b -> within(b, toDate.getCpp())).orElse(true);
            boolean ei = toDate.findBonusesEiPremiums()
                    .map(b -> within(b, toDate.getEiPremiums()))
                    .orElse(true);
            boolean cppDeducted = toDate.findBonusesCppDeducted()
                    .map(d -> within(d, toDate.findBonusesCpp().orElse(toDate.getCpp())))
                    .orElse(true);
            boolean eiDeducted = toDate.findBonusesEiPremiumsDeducted()
                    .map(d -> within(d, toDate.findBonusesEiPremiums().orElse(toDate.getEiPremiums())))
                    .orElse(true);
            if (cpp && ei && cppDeducted && eiDeducted) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            if (!cppDeducted) {
                report(context, "bonusesCppDeducted", "bonuses' CPP");
            }
            if (!eiDeducted) {
                report(context, "bonusesEiPremiumsDeducted", "bonuses' EI premiums");
            }
            if (!cpp) {
                report(context, "bonusesCpp", "cpp");
            }
            if (!ei) {
                report(context, "bonusesEiPremiums", "eiPremiums");
            }
            return false;
        }

        /** A missing total is validation's {@code @NotNull}'s to report. */
        @SuppressWarnings("ConstantValue")
        private static boolean within(Money bonuses, Money total) {
            return total == null || !bonuses.isGreaterThan(total);
        }

        private static void report(ConstraintValidatorContext context, String field, String total) {
            new Violations(context)
                    .parameter("total", total)
                    .at("must not be more than the year to date's {total}", field);
        }
    }
}
