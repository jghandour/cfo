package com.jagsits.financial.corporate.tax;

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

/**
 * A dividend received is received in the taxation year whose return lists it: its {@code receivedOn} a day of that
 * year. Reported on the day.
 */
@Documented
@Constraint(validatedBy = DividendsReceivedInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DividendsReceivedInTheYear {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DividendsReceivedInTheYear, CorporateTaxRequest> {

        static final String MESSAGE = "must be a day of the corporation's taxation year";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String message, Violations violations) {
            var requestYear = request.findYear();
            var corporations = request.getCorporations();
            if (corporations == null || requestYear.isEmpty()) {
                return;
            }
            var year = requestYear.get();
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null || corporation.getDividendsReceived() == null) {
                    continue;
                }
                var taxYear = corporation.taxYear(year);
                var received = corporation.getDividendsReceived();
                for (int j = 0; j < received.size(); j++) {
                    var row = received.get(j);
                    if (row != null
                            && row.findReceivedOn()
                                    .filter(day -> !taxYear.contains(day))
                                    .isPresent()) {
                        violations.at(message, "corporations", i, "dividendsReceived", j, "receivedOn");
                    }
                }
            }
        }
    }
}
