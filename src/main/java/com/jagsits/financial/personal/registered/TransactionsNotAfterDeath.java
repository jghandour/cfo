package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * No transaction of the holder's after their date of death (ITA ss. 146.2(1), (2)(c) and 146.6(1), (2)(c); RC728
 * Schedule A Section 2 Instruction 12): no contribution, transfer, withdrawal or distribution may be dated after
 * {@code dateOfDeath}.
 */
@Documented
@Constraint(
        validatedBy = {TransactionsNotAfterDeath.TfsaValidator.class, TransactionsNotAfterDeath.FhsaValidator.class})
@Target(TYPE)
@Retention(RUNTIME)
@interface TransactionsNotAfterDeath {

    String message() default "must not be after the date of death";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class TfsaValidator implements ConstraintValidator<TransactionsNotAfterDeath, TfsaRequest> {

        @Override
        public boolean isValid(@Nullable TfsaRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findDateOfDeath().isEmpty()) {
                return true;
            }
            LocalDate death = request.findDateOfDeath().get();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            String message = context.getDefaultConstraintMessageTemplate();
            check(
                    violations,
                    death,
                    message,
                    "contributions",
                    request.getContributions(),
                    TfsaRequest.Contribution::getDate);
            check(
                    violations,
                    death,
                    message,
                    "distributions",
                    request.getDistributions(),
                    TfsaRequest.Distribution::getDate);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static <T> void check(
                Violations violations,
                LocalDate death,
                String message,
                String list,
                List<T> items,
                Function<T, LocalDate> date) {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                var day = item == null ? null : date.apply(item);
                if (day != null && day.isAfter(death)) {
                    violations.at(message, list, i, "date");
                }
            }
        }
    }

    class FhsaValidator implements ConstraintValidator<TransactionsNotAfterDeath, FhsaRequest> {

        @Override
        public boolean isValid(@Nullable FhsaRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findDateOfDeath().isEmpty()) {
                return true;
            }
            LocalDate death = request.findDateOfDeath().get();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            String message = context.getDefaultConstraintMessageTemplate();
            TfsaValidator.check(
                    violations,
                    death,
                    message,
                    "contributions",
                    request.getContributions(),
                    FhsaRequest.Contribution::getDate);
            TfsaValidator.check(
                    violations,
                    death,
                    message,
                    "transfersFromRrsp",
                    request.getTransfersFromRrsp(),
                    FhsaRequest.TransferFromRrsp::getDate);
            TfsaValidator.check(
                    violations,
                    death,
                    message,
                    "withdrawals",
                    request.getWithdrawals(),
                    FhsaRequest.Withdrawal::getDate);
            return violations.none();
        }
    }
}
