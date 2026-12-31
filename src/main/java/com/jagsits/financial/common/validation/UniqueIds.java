package com.jagsits.financial.common.validation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Identifiable;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/** Every item in the list has a distinct id. Reported on the duplicate, e.g. "accounts[1].id". */
@Documented
@Constraint(validatedBy = UniqueIds.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface UniqueIds {

    String message() default "duplicate id {id}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<UniqueIds, List<?>> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(List<?> items, ConstraintValidatorContext context) {
            if (items == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var seen = new HashSet<>();
            boolean valid = true;
            for (int i = 0; i < items.size(); i++) {
                // A null entry is the element's own @NotNull's to report.
                var item = (Identifiable<?>) items.get(i);
                var id = item == null ? null : item.getId();
                if (id != null && !seen.add(id)) {
                    valid = false;
                    // The id is user input, so pass it as a parameter rather than in the template.
                    context.unwrap(HibernateConstraintValidatorContext.class)
                            .addMessageParameter("id", id.toString())
                            .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                            .addPropertyNode("id")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                }
            }
            return valid;
        }
    }
}
