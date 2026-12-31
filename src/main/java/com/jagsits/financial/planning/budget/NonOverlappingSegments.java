package com.jagsits.financial.planning.budget;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Comparator.comparingInt;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

@Documented
@Constraint(validatedBy = NonOverlappingSegments.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
@interface NonOverlappingSegments {

    String message() default "segments overlap at age {age}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NonOverlappingSegments, List<ScheduleSegment>> {

        @Override
        public boolean isValid(@Nullable List<ScheduleSegment> schedule, ConstraintValidatorContext context) {
            if (schedule == null) {
                return true;
            }
            var sorted = schedule.stream()
                    .sorted(comparingInt(ScheduleSegment::getFromAge))
                    .toList();
            for (int i = 1; i < sorted.size(); i++) {
                var previous = sorted.get(i - 1);
                if (previous.getToAge() == null
                        || previous.getToAge() >= sorted.get(i).getFromAge()) {
                    context.disableDefaultConstraintViolation();
                    context.unwrap(HibernateConstraintValidatorContext.class)
                            .addMessageParameter("age", sorted.get(i).getFromAge())
                            .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                            .addConstraintViolation();
                    return false;
                }
            }
            return true;
        }
    }
}
