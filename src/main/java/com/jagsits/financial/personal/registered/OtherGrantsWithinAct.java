package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherContribution;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The grants another plan was paid on a contribution are no more than the Act can pay on it: the basic grant at most
 * 20% of it and $1,000, the year's most with carried room (CESA s. 5(2)); the additional amount at most the higher
 * tier's 20% of it and $100 (s. 5(4)). Each rate's product to the cent, half up, as the calculator pays its own.
 */
@Documented
@Constraint(validatedBy = OtherGrantsWithinAct.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface OtherGrantsWithinAct {

    String message() default "is more than the Act can pay on the contribution";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<OtherGrantsWithinAct, OtherContribution> {

        private final RespRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable OtherContribution contribution, ConstraintValidatorContext context) {
            if (contribution == null || contribution.getAmount() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            report(
                    violations,
                    "basicCesg",
                    contribution.getBasicCesg(),
                    most(contribution.getAmount(), rules.basicCesgRate(), rules.annualBasicCesgMax()),
                    "s. 5(2)");
            report(
                    violations,
                    "additionalCesg",
                    contribution.getAdditionalCesg(),
                    most(contribution.getAmount(), rules.additionalCesgTier1Rate(), rules.additionalCesgTier1Max()),
                    "s. 5(4)");
            return violations.none();
        }

        private static Money most(Money amount, Rate rate, Money max) {
            return amount.times(rate)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(max);
        }

        private static void report(
                Violations violations, String field, @Nullable Money paid, Money most, String provision) {
            if (paid != null && paid.isGreaterThan(most)) {
                violations
                        .parameter("most", "$" + most.asWritten())
                        .parameter("provision", provision)
                        .at("is more than the {most} CESA {provision} can pay on the contribution", field);
            }
        }
    }
}
