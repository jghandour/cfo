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
import java.util.Objects;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The estate pays out no more of each kind than it has: each kind of dividend, foreign income (but s. 75(2)'s, the
 * contributor's: Allocation.foreignIncome), and other income out of its investment and other income. Its capital gains
 * are the return's, with those the year's dispositions leave it: the taxable part paid past its net taxable capital
 * gains isn't designated (s. 104(21)(d)) and is the beneficiaries' other income. Reported on the estate's amount.
 */
@Documented
@Constraint(validatedBy = AllocationsWithinIncome.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AllocationsWithinIncome {

    String message() default "must not be less than the allocations' total of it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AllocationsWithinIncome, EstateIncomeTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getAllocations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            String message = context.getDefaultConstraintMessageTemplate();
            boolean valid = within(
                    request,
                    request.getEligibleDividends(),
                    Allocation::getEligibleDividends,
                    "eligibleDividends",
                    message,
                    context);
            valid &= within(
                    request,
                    request.getNonEligibleDividends(),
                    Allocation::getNonEligibleDividends,
                    "nonEligibleDividends",
                    message,
                    context);
            valid &= within(
                    request,
                    request.getForeignIncome(),
                    a -> a.isDeemedIncomeOfThePerson() ? Money.ZERO : a.getForeignIncome(),
                    "foreignIncome",
                    message,
                    context);
            Money investmentAndOther = request.getInvestmentIncome() == null || request.getOtherIncome() == null
                    ? null
                    : request.getInvestmentIncome().plus(request.getOtherIncome());
            valid &= within(
                    request,
                    investmentAndOther,
                    Allocation::getOtherIncome,
                    "otherIncome",
                    "with investmentIncome, must not be less than the allocations' total of otherIncome",
                    context);
            return valid;
        }

        @SuppressWarnings("ConstantValue")
        static boolean within(
                EstateIncomeTaxRequest request,
                @Nullable Money available,
                Function<Allocation, @Nullable Money> kind,
                String field,
                String message,
                ConstraintValidatorContext context) {
            if (available == null) {
                return true;
            }
            Money allocated = request.getAllocations().stream()
                    .filter(Objects::nonNull)
                    .map(kind)
                    .filter(Objects::nonNull)
                    .reduce(Money.ZERO, Money::plus);
            if (!allocated.minus(available.atLeastZero()).isPositive()) {
                return true;
            }
            new Violations(context).at(message, field);
            return false;
        }
    }
}
