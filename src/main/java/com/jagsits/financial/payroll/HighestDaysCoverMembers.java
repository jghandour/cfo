package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * An associated group's most days of a member's establishment in the province while eligible are at least the
 * employer's own and each other member's given, empty days being the whole of the pays' year; a group is only employers
 * eligible at some time in the year (the province's payroll tax Act), so one that isn't counts for none. Reported on
 * {@code payrollTax.groups[i].highestDays}.
 */
@Documented
@Constraint(validatedBy = HighestDaysCoverMembers.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface HighestDaysCoverMembers {

    String message() default "must be at least the most days of an eligible member's establishment ({days})";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<HighestDaysCoverMembers, PayrollRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest request, ConstraintValidatorContext context) {
            var facts = request == null ? null : request.getPayrollTax();
            var year = request == null || request.getEmployees() == null ? Optional.<Year>empty() : request.findYear();
            if (facts == null || facts.getGroups() == null || year.isEmpty()) {
                return true;
            }
            int days = year.get().length();
            boolean valid = true;
            for (int i = 0; i < facts.getGroups().size(); i++) {
                var group = facts.getGroups().get(i);
                if (group == null || group.findHighestDays().isEmpty()) {
                    continue;
                }
                int most = facts.isEligible() ? facts.findEstablishmentDays().orElse(days) : 0;
                for (var member : group.getMembers() == null ? List.<PayrollRequest.Member>of() : group.getMembers()) {
                    if (member != null && member.isEligible()) {
                        most = Math.max(most, member.findEstablishmentDays().orElse(days));
                    }
                }
                if (group.findHighestDays().get() < most) {
                    valid = false;
                    var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
                    hibernate.addMessageParameter("days", most);
                    context.disableDefaultConstraintViolation();
                    new Violations(context)
                            .at(
                                    context.getDefaultConstraintMessageTemplate(),
                                    "payrollTax",
                                    "groups",
                                    i,
                                    "highestDays");
                }
            }
            return valid;
        }
    }
}
