package com.jagsits.financial.personal.benefit.oas;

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
 * A base year's income is given once: as the income for the GIS or as the return it's worked out from (OAS Act s. 2
 * "income"), the applicant's and the spouse's each; a statement of estimated income's base year without employment or
 * pension income (s. 14(2)(c)) is given unless that return is, and then the return's net income as though without
 * them; so too the incomes an earlier determination showed (paid). Reported on the field to give or leave out.
 */
@Documented
@Constraint(validatedBy = IncomeOrReturn.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface IncomeOrReturn {

    String message() default "must not be null";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<IncomeOrReturn, GisRequest> {

        private static final String LEFT_OUT = "must be left out with baseYearReturn";
        private static final String SPOUSE_LEFT_OUT = "must be left out with spouseBaseYearReturn";

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            String required = context.getDefaultConstraintMessageTemplate();
            boolean filed = request.findBaseYearReturn().isPresent();
            boolean spouseFiled = request.findSpouseBaseYearReturn().isPresent();
            if (!filed && request.findIncome().isEmpty()) {
                violations.at(required, "income");
            }
            if (filed && request.findIncome().isPresent()) {
                violations.at(LEFT_OUT, "income");
            }
            if (filed && isGiven(request.getEmploymentIncome())) {
                violations.at(LEFT_OUT, "employmentIncome");
            }
            if (spouseFiled && isGiven(request.getSpouseIncome())) {
                violations.at(SPOUSE_LEFT_OUT, "spouseIncome");
            }
            if (spouseFiled && isGiven(request.getSpouseEmploymentIncome())) {
                violations.at(SPOUSE_LEFT_OUT, "spouseEmploymentIncome");
            }
            if (!filed
                    && request.findEstimatedIncome()
                            .filter(s -> s.findOtherBaseYearIncome().isEmpty())
                            .isPresent()) {
                violations.at(required, "estimatedIncome", "otherBaseYearIncome");
            }
            if (!spouseFiled
                    && request.findSpouseEstimatedIncome()
                            .filter(s -> s.findOtherBaseYearIncome().isEmpty())
                            .isPresent()) {
                violations.at(required, "spouseEstimatedIncome", "otherBaseYearIncome");
            }
            if (request.findEstimatedIncome()
                    .filter(s -> s.findOtherBaseYearIncome().isEmpty())
                    .flatMap(s -> request.findBaseYearReturn())
                    .filter(r ->
                            r.findNetIncomeWithoutEmploymentBusinessOrPension().isEmpty())
                    .isPresent()) {
                violations.at(required, "baseYearReturn", "netIncomeWithoutEmploymentBusinessOrPension");
            }
            if (request.findSpouseEstimatedIncome()
                    .filter(s -> s.findOtherBaseYearIncome().isEmpty())
                    .flatMap(s -> request.findSpouseBaseYearReturn())
                    .filter(r ->
                            r.findNetIncomeWithoutEmploymentBusinessOrPension().isEmpty())
                    .isPresent()) {
                violations.at(required, "spouseBaseYearReturn", "netIncomeWithoutEmploymentBusinessOrPension");
            }
            var paid = request.findPaid().orElse(null);
            if (paid != null) {
                boolean paidFiled = paid.findBaseYearReturn().isPresent();
                boolean paidSpouseFiled = paid.findSpouseBaseYearReturn().isPresent();
                if (!paidFiled && paid.findIncome().isEmpty()) {
                    violations.at(required, "paid", "income");
                }
                if (paidFiled && paid.findIncome().isPresent()) {
                    violations.at(LEFT_OUT, "paid", "income");
                }
                if (paidFiled && isGiven(paid.getEmploymentIncome())) {
                    violations.at(LEFT_OUT, "paid", "employmentIncome");
                }
                if (paidSpouseFiled && isGiven(paid.getSpouseIncome())) {
                    violations.at(SPOUSE_LEFT_OUT, "paid", "spouseIncome");
                }
                if (paidSpouseFiled && isGiven(paid.getSpouseEmploymentIncome())) {
                    violations.at(SPOUSE_LEFT_OUT, "paid", "spouseEmploymentIncome");
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean isGiven(Money amount) {
            return amount != null && !amount.isZero();
        }
    }
}
