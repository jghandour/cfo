package com.jagsits.financial.common;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotNull;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@DatePeriod.EndsAfterItStarts
public class DatePeriod implements Dated {

    @NotNull
    LocalDate from;

    @NotNull
    LocalDate to;

    @Documented
    @Constraint(validatedBy = EndsAfterItStarts.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface EndsAfterItStarts {

        String message() default "must be after from";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<EndsAfterItStarts, Dated> {

            @SuppressWarnings("ConstantValue")
            @Override
            public boolean isValid(Dated period, ConstraintValidatorContext context) {
                if (period == null
                        || period.getFrom() == null
                        || period.getTo() == null
                        || period.getTo().isAfter(period.getFrom())) {
                    return true;
                }
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "to");
                return false;
            }
        }
    }
}
