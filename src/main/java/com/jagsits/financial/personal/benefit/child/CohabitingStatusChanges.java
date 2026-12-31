package com.jagsits.financial.personal.benefit.child;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * The marital status changes are after the base year (its last day's spouse is the request's), in date order, each one
 * that can follow the status before it (a new spouse while not living with one, a separation or a death while living
 * with one, from the spouse at the base year's end), a new spouse given with a marriage or common-law partnership and
 * only then. Reported on the change.
 */
@Documented
@Constraint(validatedBy = CohabitingStatusChanges.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CohabitingStatusChanges {

    String message() default "must be after the base year, {baseYear}: its last day's spouse is the spouse";

    String orderMessage() default "must not be before the change before it";

    String withSpouseMessage() default "must be SEPARATED or WIDOWED while living with a spouse";

    String withoutSpouseMessage() default "must be MARRIED or LIVING_COMMON_LAW while not living with a spouse";

    String newSpouseMessage() default "must be given for a marriage or a common-law partnership";

    String noNewSpouseMessage() default "must be left out but for a marriage or a common-law partnership";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<CohabitingStatusChanges, ChildBenefitRequest> {

        private String afterBaseYear = "";
        private String inOrder = "";
        private String withSpouse = "";
        private String withoutSpouse = "";
        private String newSpouse = "";
        private String noNewSpouse = "";

        @Override
        public void initialize(CohabitingStatusChanges constraint) {
            afterBaseYear = constraint.message();
            inOrder = constraint.orderMessage();
            withSpouse = constraint.withSpouseMessage();
            withoutSpouse = constraint.withoutSpouseMessage();
            newSpouse = constraint.newSpouseMessage();
            noNewSpouse = constraint.noNewSpouseMessage();
        }

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(ChildBenefitRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getMaritalStatusChanges() == null) {
                return true;
            }
            var baseYear = request.findBenefitYear().map(BenefitYear::baseYear);
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            baseYear.ifPresent(year -> hibernate.addMessageParameter("baseYear", year));
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            boolean cohabiting = request.findSpouse().isPresent();
            LocalDate before = null;
            var changes = request.getMaritalStatusChanges();
            for (int i = 0; i < changes.size(); i++) {
                var change = changes.get(i);
                if (change == null) {
                    continue;
                }
                var date = change.getDate();
                if (date != null
                        && baseYear.filter(year -> !date.isAfter(Years.lastDay(year)))
                                .isPresent()) {
                    violations.at(afterBaseYear, "maritalStatusChanges", i, "date");
                } else if (date != null && before != null && date.isBefore(before)) {
                    violations.at(inOrder, "maritalStatusChanges", i, "date");
                }
                if (date != null) {
                    before = date;
                }
                var status = change.getStatus();
                if (status == null) {
                    continue;
                }
                if (status.cohabiting() == cohabiting) {
                    violations.at(cohabiting ? withSpouse : withoutSpouse, "maritalStatusChanges", i, "status");
                }
                if (status.cohabiting() != change.findSpouse().isPresent()) {
                    violations.at(status.cohabiting() ? newSpouse : noNewSpouse, "maritalStatusChanges", i, "spouse");
                }
                cohabiting = status.cohabiting();
            }
            return violations.none();
        }
    }
}
