package com.jagsits.financial.personal.attribution;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.DividendType;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** A taxable dividend's type (s. 89(1) "taxable dividend"): a capital dividend (s. 83(2)) isn't one. */
@Documented
@Constraint(validatedBy = TaxableDividend.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface TaxableDividend {

    String message() default "must be ELIGIBLE or NON_ELIGIBLE: a capital dividend isn't a taxable dividend";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TaxableDividend, DividendType> {

        @Override
        public boolean isValid(@Nullable DividendType type, ConstraintValidatorContext context) {
            return type != DividendType.CAPITAL;
        }
    }
}
