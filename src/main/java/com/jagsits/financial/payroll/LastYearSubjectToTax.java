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
import java.time.Year;
import java.util.Optional;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * The years before subject to the province's payroll tax include last year where the request gives remuneration paid
 * in it above nil: an employer paying remuneration in the province in a year is subject to its payroll tax in that
 * year, owing any or not (docs/model/payroll.md). Reported on {@code payrollTax.yearsSubjectToTax}.
 */
@Documented
@Constraint(validatedBy = LastYearSubjectToTax.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface LastYearSubjectToTax {

    String message() default "must include {last}: remuneration paid in it makes it a year subject to the tax";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<LastYearSubjectToTax, PayrollRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest request, ConstraintValidatorContext context) {
            var facts = request == null ? null : request.getPayrollTax();
            var year = request == null || request.getEmployees() == null ? Optional.<Year>empty() : request.findYear();
            if (facts == null
                    || facts.getYearsSubjectToTax() == null
                    || year.isEmpty()
                    || facts.findPriorYearRemuneration()
                            .filter(Money::isPositive)
                            .isEmpty()) {
                return true;
            }
            var last = year.get().minusYears(1);
            if (facts.getYearsSubjectToTax().contains(last)) {
                return true;
            }
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            hibernate.addMessageParameter("last", last);
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .at(context.getDefaultConstraintMessageTemplate(), "payrollTax", "yearsSubjectToTax");
            return false;
        }
    }
}
