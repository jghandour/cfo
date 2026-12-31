package com.jagsits.financial.hst;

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
import lombok.RequiredArgsConstructor;

/** ITA s. 248(1) "zero-emission vehicle" (b). Reported on the year. */
@Documented
@Constraint(validatedBy = ZeroEmissionVehicleYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ZeroEmissionVehicleYears {

    String message() default
            "must be from 2019 to 2033: a zero-emission vehicle is acquired after March 18, 2019 and before 2034";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ZeroEmissionVehicleYears, HstRequest> {

        private final HstRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            var vehicles = request == null ? null : request.getZeroEmissionPassengerVehicles();
            if (vehicles == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Year first = rules.zeroEmissionVehicleFirstYear();
            Year last = rules.zeroEmissionVehicleLastYear();
            for (int i = 0; i < vehicles.size(); i++) {
                var vehicle = vehicles.get(i);
                Year year = vehicle == null ? null : vehicle.getYear();
                if (year != null && (year.isBefore(first) || year.isAfter(last))) {
                    violations.at(
                            context.getDefaultConstraintMessageTemplate(), "zeroEmissionPassengerVehicles", i, "year");
                }
            }
            return violations.none();
        }
    }
}
