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
import org.jspecify.annotations.Nullable;

/**
 * Split income's dividends are among the T5 and T3 slips' (T1206 takes them from lines 12000 and 12010), its other
 * income among line 13000's.
 */
@Documented
@Constraint(validatedBy = SplitDividendsWithinSlips.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SplitDividendsWithinSlips {

    String message() default "must not be more than the t5Slips' and t3Slips' dividends of its kind, which include it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SplitDividendsWithinSlips, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || person.getT5Slips() == null
                    || person.getT3Slips() == null
                    || person.getT5Slips().stream()
                            .anyMatch(s -> s == null
                                    || s.getEligibleDividends() == null
                                    || s.getNonEligibleDividends() == null)
                    || person.getT3Slips().stream()
                            .anyMatch(s -> s == null
                                    || s.getEligibleDividends() == null
                                    || s.getNonEligibleDividends() == null
                                    || s.getOtherIncome() == null
                                    || s.getQualifyingPensionIncome() == null)) {
                return true;
            }
            boolean eligible = past(person.getSplitEligibleDividends(), person.getSlipEligibleDividends());
            boolean nonEligible = past(person.getSplitNonEligibleDividends(), person.getSlipNonEligibleDividends());
            Money otherAvailable = person.getOtherIncome() == null
                    ? Money.ZERO
                    : person.getOtherIncome().plus(person.getSlipOtherIncome());
            boolean other = person.getOtherIncome() != null && past(person.getSplitOtherIncome(), otherAvailable);
            if (!eligible && !nonEligible && !other) {
                return true;
            }
            var violations = new Violations(context);
            if (eligible) {
                violations.at(violations.defaultMessage(), "splitEligibleDividends");
            }
            if (nonEligible) {
                violations.at(violations.defaultMessage(), "splitNonEligibleDividends");
            }
            if (other) {
                violations.at("must not be more than otherIncome, which includes it", "splitOtherIncome");
            }
            return false;
        }

        /** A negative slip is reported on its own field. */
        private static boolean past(@Nullable Money split, Money slips) {
            return split != null && !slips.isNegative() && split.isGreaterThan(slips);
        }
    }
}
