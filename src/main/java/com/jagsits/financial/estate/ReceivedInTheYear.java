package com.jagsits.financial.estate;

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

/** The dividends received on a holding's shares are the trust's by the end of its taxation year (s. 112(3.2)). */
@Documented
@Constraint(validatedBy = ReceivedInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ReceivedInTheYear {

    String message() default "is after the taxation year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ReceivedInTheYear, EstateIncomeTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getHoldings() == null
                    || request.getTrustType() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                var parts = holding == null ? null : holding.getDividendsOnTheShares();
                for (int j = 0; parts != null && j < parts.size(); j++) {
                    var received = parts.get(j) == null ? null : parts.get(j).getReceived();
                    for (int k = 0; received != null && k < received.size(); k++) {
                        var day = received.get(k);
                        if (day != null
                                && day.getDate() != null
                                && day.getDate().isAfter(request.getTaxYearEnd())) {
                            violations.at(
                                    context.getDefaultConstraintMessageTemplate(),
                                    "holdings",
                                    i,
                                    "dividendsOnTheShares",
                                    j,
                                    "received",
                                    k,
                                    "date");
                        }
                    }
                }
            }
            return violations.none();
        }
    }
}
