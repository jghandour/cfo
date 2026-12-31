package com.jagsits.financial.planning.stress.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.stress.MarketCase;
import com.jagsits.financial.planning.stress.PathStart;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** A start at a date or an event (from AT) has one in at, one the calendar alone dates; another start has none. */
@Documented
@Constraint(validatedBy = CalendarStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface CalendarStart {

    String message() default "must be a date, a retirement, an age or a death, or the January after one";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CalendarStart, PathStart> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable PathStart start, ConstraintValidatorContext context) {
            if (start == null || start.getFrom() == null) {
                return true;
            }
            var at = start.findAt();
            String message = null;
            if (start.getFrom() == MarketCase.From.AT && at.isEmpty()) {
                message = "must not be null when from is AT";
            } else if (start.getFrom() != MarketCase.From.AT && at.isPresent()) {
                message = "must be empty unless from is AT";
            } else if (at.filter(date -> !PathStart.onCalendar(date)).isPresent()) {
                message = context.getDefaultConstraintMessageTemplate();
            }
            if (message == null) {
                return true;
            }
            new Violations(context).at(message, "at");
            return false;
        }
    }
}
