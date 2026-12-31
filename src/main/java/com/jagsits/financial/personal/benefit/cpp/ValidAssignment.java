package com.jagsits.financial.personal.benefit.cpp;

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
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * An assignment is approved in a month the circumstances of s. 65.1(6) or (7) exist: both retirement pensions payable,
 * or the contributor's with the spouse a non-contributor who has reached 60 (at the beginning of the month after the
 * birthday's, s. 2(2)). Reported on assignment.approved, and on a non-contributor's contributorFrom before it.
 */
@Documented
@Constraint(validatedBy = ValidAssignment.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidAssignment {

    String message() default "must not be before both retirement pensions are payable (CPP Act s. 65.1(6))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidAssignment, CppCalculator.OneStart> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.OneStart start, ConstraintValidatorContext context) {
            var assignment = start == null ? null : start.findAssignment().orElse(null);
            if (assignment == null || start.getFirstPayment() == null || assignment.getApproved() == null) {
                return true;
            }
            YearMonth approved = assignment.getApproved();
            return switch (assignment.getSpouse()) {
                case null -> true;
                case CppCalculator.ContributingSpouse spouse ->
                    spouse.getFirstPayment() == null
                            || !approved.isBefore(rules.sharingCircumstancesFrom(start.getFirstPayment(), spouse))
                            || report(context, context.getDefaultConstraintMessageTemplate(), "approved");
                case CppCalculator.NonContributingSpouse spouse -> {
                    if (spouse.getBirthDate() == null) {
                        yield true;
                    }
                    boolean valid = !approved.isBefore(rules.sharingCircumstancesFrom(start.getFirstPayment(), spouse))
                            || reportAge(context);
                    yield spouse.findContributorFrom()
                                    .filter(from -> !from.isAfter(approved))
                                    .isEmpty()
                            ? valid
                            : report(
                                    context,
                                    "must be after approved (CPP Act s. 65.1(7)(a))",
                                    "spouse",
                                    "contributorFrom");
                }
            };
        }

        private boolean reportAge(ConstraintValidatorContext context) {
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class).addMessageParameter("age", rules.sharingAge());
            new Violations(context)
                    .at(
                            "must not be before the contributor's retirement pension is payable and the spouse has"
                                    + " reached {age} (CPP Act s. 65.1(7))",
                            "assignment",
                            "approved");
            return false;
        }

        private static boolean report(ConstraintValidatorContext context, String message, String... path) {
            context.disableDefaultConstraintViolation();
            var fullPath = new Object[path.length + 1];
            fullPath[0] = "assignment";
            System.arraycopy(path, 0, fullPath, 1, path.length);
            new Violations(context).at(message, fullPath);
            return false;
        }
    }
}
