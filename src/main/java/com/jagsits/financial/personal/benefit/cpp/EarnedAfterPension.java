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
import java.time.Year;
import java.util.List;

/**
 * Post-retirement earnings are a year's from the one the pension becomes payable in (s. 59.1) to the one an election to
 * stop is made in (none after is contributory, s. 12(1)(c)). Reported on postRetirementEarnings[i]'s year.
 */
@Documented
@Constraint(validatedBy = EarnedAfterPension.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EarnedAfterPension {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EarnedAfterPension, CppCalculator.OneStart> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.OneStart start, ConstraintValidatorContext context) {
            if (start == null || start.getFirstPayment() == null || start.getPostRetirementEarnings() == null) {
                return true;
            }
            Year first = Year.from(start.getFirstPayment());
            List<CppCalculator.PostRetirementEarnings> earned = start.getPostRetirementEarnings();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            for (int i = 0; i < earned.size(); i++) {
                var e = earned.get(i);
                if (e == null) {
                    continue;
                }
                if (e.getYear() != null && e.getYear().isBefore(first)) {
                    violations.at("must not be before firstPayment's year", "postRetirementEarnings", i, "year");
                }
                if (e.getYear() != null
                        && start.findElectedToStop()
                                .filter(elected -> e.getYear().isAfter(Year.from(elected)))
                                .isPresent()) {
                    violations.at("must not be after electedToStop's year", "postRetirementEarnings", i, "year");
                }
            }
            return violations.none();
        }
    }
}
