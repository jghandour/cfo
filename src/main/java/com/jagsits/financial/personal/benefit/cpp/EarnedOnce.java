package com.jagsits.financial.personal.benefit.cpp;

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
import java.time.Year;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * ONE_START's post-retirement earnings are for years the source's income received doesn't give, which are the year's
 * already (s. 59.1), reported on starts.postRetirementEarnings[i].year; and Service Canada's estimate takes income
 * received only for them, so not for EACH_AGE, which gives none (source.incomeReceived).
 */
@Documented
@Constraint(validatedBy = EarnedOnce.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EarnedOnce {

    String message() default "must not be a year source.incomeReceived gives";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EarnedOnce, CppEstimateRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var starts = request.getStarts();
            if (starts == null) {
                return true;
            }
            if (starts.isEachAge()
                    && request.getSource() instanceof CppServiceCanadaEstimate estimate
                    && estimate.getIncomeReceived() != null
                    && !estimate.getIncomeReceived().isEmpty()) {
                context.disableDefaultConstraintViolation();
                new Violations(context)
                        .at(
                                "is read only for ONE_START's post-retirement earnings: EACH_AGE gives none",
                                "source",
                                "incomeReceived");
                return false;
            }
            var postRetirementEarnings = starts.postRetirementEarnings();
            if (postRetirementEarnings == null || postRetirementEarnings.isEmpty()) {
                return true;
            }
            Map<YearMonth, Money> months = switch (request.getSource()) {
                case null -> null;
                case CppEarningsRecord record -> record.getIncomeReceived();
                case CppServiceCanadaEstimate estimate -> estimate.getIncomeReceived();
            };
            Set<Year> received = new HashSet<>();
            if (months != null) {
                months.keySet().stream()
                        .filter(Objects::nonNull)
                        .map(Year::from)
                        .forEach(received::add);
            }
            if (request.getSource() instanceof CppEarningsRecord record && record.getSelfEmployedEarnings() != null) {
                record.getSelfEmployedEarnings().keySet().stream()
                        .filter(Objects::nonNull)
                        .forEach(received::add);
            }
            if (received.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            for (int i = 0; i < postRetirementEarnings.size(); i++) {
                var earned = postRetirementEarnings.get(i);
                if (earned == null || earned.getYear() == null || !received.contains(earned.getYear())) {
                    continue;
                }
                violations.at(
                        context.getDefaultConstraintMessageTemplate(), "starts", "postRetirementEarnings", i, "year");
            }
            return violations.none();
        }
    }
}
