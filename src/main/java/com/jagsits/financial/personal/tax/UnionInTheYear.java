package com.jagsits.financial.personal.tax;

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

/**
 * A union's day only for a couple of two, in the request's year after its first day, the months married counting from
 * its month. Reported on unionDate.
 */
@Documented
@Constraint(validatedBy = UnionInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface UnionInTheYear {

    String message() default
            "must be for a couple of two, in the year after its first day, with monthsMarried counting from its month";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<UnionInTheYear, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findUnionDate().isEmpty()) {
                return true;
            }
            var date = request.findUnionDate().get();
            boolean valid = request.isCouple()
                    && request.getPeople() != null
                    && request.getPeople().size() == 2
                    && request.findYear().map(y -> y.equals(Year.from(date))).orElse(true)
                    && date.getDayOfYear() > 1
                    && request.getMonthsMarried() == 13 - date.getMonthValue();
            if (!valid) {
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "unionDate");
            }
            return valid;
        }
    }
}
