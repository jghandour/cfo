package com.jagsits.financial.planning.insurance;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

@Documented
@Constraint(validatedBy = DistinctPolicyYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DistinctPolicyYears {

    String message() default "policy year {year} is given twice";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DistinctPolicyYears, PermanentPolicy> {

        @Override
        // A validator nested in its annotation is public, the policy kind it checks this package's own.
        @SuppressWarnings({"ConstantValue", "ClassEscapesDefinedScope"})
        public boolean isValid(PermanentPolicy policy, ConstraintValidatorContext context) {
            if (policy == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            var seen = new HashSet<Integer>();
            boolean valid = true;
            var values = policy.getValues();
            for (int i = 0; i < values.size(); i++) {
                var year = values.get(i) == null ? null : values.get(i).getYearsInForce();
                if (year != null && !seen.add(year)) {
                    valid = false;
                    hibernate
                            .addMessageParameter("year", year)
                            .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                            .addPropertyNode("values")
                            .addPropertyNode("yearsInForce")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                }
            }
            return valid;
        }
    }
}
