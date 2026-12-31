package com.jagsits.financial.personal.tax;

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
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A pre-1986 capital loss balance is at most the net capital losses of the years before 1986 still unapplied (s.
 * 111(8) "pre-1986 capital loss balance": A, each such loss less what was claimed of it, and B, 1985's at most, before
 * the capital gains deductions C to E.1 take it down). Reported on the balance.
 */
@Documented
@Constraint(validatedBy = Pre1986BalanceWithinItsLosses.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface Pre1986BalanceWithinItsLosses {

    String message() default "must not be more than the netCapitalLosses of loss years before 1986";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<Pre1986BalanceWithinItsLosses, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null || within(person.getPre1986CapitalLossBalance(), person.getNetCapitalLosses())) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "pre1986CapitalLossBalance");
            return false;
        }

        /**
         * Whether {@code balance} is within the losses of the loss years before 1986 among {@code netCapitalLosses};
         * where either isn't given yet, it is (their own constraints report them).
         */
        @SuppressWarnings("ConstantValue")
        public static boolean within(@Nullable Money balance, @Nullable Map<Year, Money> netCapitalLosses) {
            return balance == null
                    || netCapitalLosses == null
                    || netCapitalLosses.values().stream().anyMatch(loss -> loss == null)
                    || !balance.isGreaterThan(Money.sum(netCapitalLosses.entrySet().stream()
                            .filter(e -> PersonalTaxRequest.Taxpayer.inPre1986Balance(e.getKey()))
                            .map(Map.Entry::getValue)
                            .toList()));
        }
    }
}
