package com.jagsits.financial.accounting.compliance;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** {@code taxYearEnd} must be on or after {@code taxYearStart} and within a 53-week fiscal period (ITA s. 249.1(1)(a)). */
@Documented
@Constraint(validatedBy = ValidComplianceDates.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidComplianceDates {

    String message() default "invalid compliance dates";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidComplianceDates, ComplianceRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable ComplianceRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getTaxYearStart() == null || request.getTaxYearEnd() == null) {
                return true;
            }
            var violations = new Violations(context);
            if (request.getTaxYearEnd().isBefore(request.getTaxYearStart())) {
                violations.at("must be on or after taxYearStart", "taxYearEnd");
            } else {
                var start = request.getTaxYearStart();
                var end = request.getTaxYearEnd();
                var taxYear = TaxYear.builder().start(start).end(end).build();
                if (taxYear.isLongerThanAFiscalPeriod()) {
                    violations.at("must be within 53 weeks of taxYearStart", "taxYearEnd");
                }
                if (request.getDividends() != null) {
                    for (int i = 0; i < request.getDividends().size(); i++) {
                        var dividend = request.getDividends().get(i);
                        if (dividend != null
                                && dividend.getPayableDate() != null
                                && outside(dividend.getPayableDate(), start, end)) {
                            violations.at(
                                    "must fall within the taxation year [taxYearStart, taxYearEnd]",
                                    "dividends",
                                    i,
                                    "payableDate");
                        }
                    }
                }
                if (request.getRedemptions() != null) {
                    for (int i = 0; i < request.getRedemptions().size(); i++) {
                        var redemption = request.getRedemptions().get(i);
                        if (redemption != null
                                && redemption.getDate() != null
                                && outside(redemption.getDate(), start, end)) {
                            violations.at(
                                    "must fall within the taxation year [taxYearStart, taxYearEnd]",
                                    "redemptions",
                                    i,
                                    "date");
                        }
                    }
                }
                request.findEstateFreeze().ifPresent(freeze -> {
                    if (freeze.getDate() != null && outside(freeze.getDate(), start, end)) {
                        violations.at(
                                "must fall within the taxation year [taxYearStart, taxYearEnd]",
                                "estateFreeze",
                                "date");
                    }
                });
                request.findWindUp().ifPresent(windUp -> {
                    if (windUp.getResolutionDate() != null && outside(windUp.getResolutionDate(), start, end)) {
                        violations.at(
                                "must fall within the taxation year [taxYearStart, taxYearEnd]",
                                "windUp",
                                "resolutionDate");
                    }
                });
            }
            return violations.none();
        }

        private static boolean outside(LocalDate date, LocalDate start, LocalDate end) {
            return date.isBefore(start) || date.isAfter(end);
        }
    }
}
