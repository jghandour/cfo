package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each accumulated income payment one the plan may make (ITA s. 146.1(2)(d.1)(iii)): after the 9th year following the
 * year the plan was entered into, to a beneficiary who attained 21 before it and isn't eligible for an EAP ((A)); or in
 * the year the plan must be terminated ((B)). Without the year the plan was opened, (A)'s year isn't tested and (B)
 * can't be. A beneficiary's death ((C)) and the subscriber's residence ((i)) the request doesn't say: every beneficiary
 * is taken to be living, the subscriber resident.
 */
@Documented
@Constraint(validatedBy = AipsPermitted.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AipsPermitted {

    String message() default "is an accumulated income payment s. 146.1(2)(d.1)(iii) doesn't permit";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<AipsPermitted, RespRequest> {

        private final RespRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable RespRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getBirthDate() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var withdrawals = request.getWithdrawals();
            for (int i = 0; i < withdrawals.size(); i++) {
                var w = withdrawals.get(i);
                if (w == null || w.getType() != Withdrawal.Type.AIP || w.getDate() == null || permitted(request, w)) {
                    continue;
                }
                violations.at(context.getDefaultConstraintMessageTemplate(), "withdrawals", i);
            }
            return violations.none();
        }

        private boolean permitted(RespRequest request, Withdrawal aip) {
            Year paid = Year.from(aip.getDate());
            var opened = request.findPlanOpenedYear();
            boolean afterNinthYear = opened.map(o -> paid.isAfter(o.plusYears(rules.aipYearsAfterOpening())))
                    .orElse(true);
            boolean attained21 =
                    !request.getBirthDate().plusYears(rules.aipMinAge()).isAfter(aip.getDate());
            boolean terminationYear = opened.map(
                            o -> paid.equals(o.plusYears(rules.terminationYears(request.isSpecifiedPlan()))))
                    .orElse(false);
            return (afterNinthYear && attained21 && !request.isBeneficiaryEligibleForEap()) || terminationYear;
        }
    }
}
