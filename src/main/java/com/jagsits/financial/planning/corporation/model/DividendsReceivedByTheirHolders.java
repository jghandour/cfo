package com.jagsits.financial.planning.corporation.model;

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
import org.jspecify.annotations.Nullable;

/**
 * A holding's dividends received before the plan are its holder's kind's: dividendsReceivedBefore a corporation's (s.
 * 112(3)(b)), capitalDividendsReceivedBefore and taxableDividendsReceivedBefore a person's (s. 112(3)(a)); a trust's are
 * its own opening's (Trust.Opening.dividendsOnTheShares, s. 112(3.2)).
 */
@Documented
@Constraint(validatedBy = DividendsReceivedByTheirHolders.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DividendsReceivedByTheirHolders {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DividendsReceivedByTheirHolders, Corporation> {

        private static final String CORPORATIONS = "only a corporation's holding takes it (s. 112(3)(b))";
        private static final String PEOPLE = "only a person's holding takes it (s. 112(3)(a))";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Corporation corporation, ConstraintValidatorContext context) {
            if (corporation == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var shareholders = corporation.getShareholders();
            for (int i = 0; i < shareholders.size(); i++) {
                var holderId = shareholders.get(i).getHolderId();
                if (holderId == null) {
                    continue;
                }
                boolean corporate = holderId.findCorporation().isPresent();
                boolean person = holderId.findPerson().isPresent();
                var holdings = shareholders.get(i).getHoldings();
                for (int j = 0; j < holdings.size(); j++) {
                    var holding = holdings.get(j);
                    if (!corporate) {
                        given(
                                violations,
                                CORPORATIONS,
                                holding.getDividendsReceivedBefore(),
                                "dividendsReceivedBefore",
                                i,
                                j);
                    }
                    if (!person) {
                        given(
                                violations,
                                PEOPLE,
                                holding.getCapitalDividendsReceivedBefore(),
                                "capitalDividendsReceivedBefore",
                                i,
                                j);
                        given(
                                violations,
                                PEOPLE,
                                holding.getTaxableDividendsReceivedBefore(),
                                "taxableDividendsReceivedBefore",
                                i,
                                j);
                    }
                }
            }
            return violations.none();
        }

        /** Reports a positive figure where its holder's kind does not take it. */
        private static void given(
                Violations violations, String message, @Nullable Money amount, String field, int i, int j) {
            if (amount == null || !amount.isPositive()) {
                return;
            }
            violations.at(message, "shareholders", i, "holdings", j, field);
        }
    }
}
