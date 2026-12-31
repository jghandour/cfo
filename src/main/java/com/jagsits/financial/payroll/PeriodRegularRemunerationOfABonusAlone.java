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
import org.jspecify.annotations.Nullable;

/**
 * A pay period's regular remuneration paid on another day (Income Tax Regulations s. 103(2)(a)(i)) is given only with a
 * bonus paid on its own: not on a pay with no bonus, nor a retroactive increase (s. 103(3) reads the rates), nor a pay
 * with gross pay, arrears or taxable benefits of its own, which are its period's then. Reported on the field.
 */
@Documented
@Constraint(validatedBy = PeriodRegularRemunerationOfABonusAlone.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PeriodRegularRemunerationOfABonusAlone {

    String message() default "must be left out of a pay with no bonus";

    String retroactiveIncrease() default "must be left out of a retroactive increase";

    String regularPay() default "must be left out of a pay with regular remuneration of its own";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PeriodRegularRemunerationOfABonusAlone, PayPeriodRequest> {

        private String retroactiveIncrease = "";
        private String regularPay = "";

        @Override
        public void initialize(PeriodRegularRemunerationOfABonusAlone annotation) {
            retroactiveIncrease = annotation.retroactiveIncrease();
            regularPay = annotation.regularPay();
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findPayPeriodRegularRemuneration().isEmpty()) {
                return true;
            }
            String message = refusal(request, context.getDefaultConstraintMessageTemplate());
            if (message == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, "payPeriodRegularRemuneration");
            return false;
        }

        /** Missing amounts are validation's {@code @NotNull}'s to report. */
        @SuppressWarnings("ConstantValue")
        private @Nullable String refusal(PayPeriodRequest request, String noBonus) {
            if (request.getBonus() != null && !request.getBonus().isPositive()) {
                return noBonus;
            }
            if (request.getBonusType() == PayPeriodRequest.BonusType.RETROACTIVE_INCREASE) {
                return retroactiveIncrease;
            }
            return positive(request.getGrossPay())
                            || positive(request.getArrears())
                            || positive(request.getTaxableBenefits())
                    ? regularPay
                    : null;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean positive(Money amount) {
            return amount != null && amount.isPositive();
        }
    }
}
