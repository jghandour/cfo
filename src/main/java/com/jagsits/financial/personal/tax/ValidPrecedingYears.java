package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;

/**
 * Each entry of {@code precedingYears} is one of the three years before the request's year (each once, with no
 * preceding years of its own), under the law the request is worked out under.
 */
@Documented
@Constraint(validatedBy = ValidPrecedingYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidPrecedingYears {

    String message() default "must be valid preceding years";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidPrecedingYears, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPrecedingYears() == null
                    || request.getPrecedingYears().isEmpty()) {
                return true;
            }
            var errors = new ArrayList<ValidationError>();
            var year = request.findYear();
            var seen = new HashSet<Year>();
            var preceding = request.getPrecedingYears();
            for (int p = 0; p < preceding.size(); p++) {
                var entry = preceding.get(p);
                if (entry == null) {
                    continue;
                }
                String at = "precedingYears[" + p + "]";
                var entryYear = entry.findYear();
                if (entryYear.isEmpty()) {
                    errors.add(ValidationError.of(at + ".year", "must be given"));
                } else if (year.isPresent()) {
                    Year py = entryYear.get();
                    if (!py.isBefore(year.get()) || py.isBefore(year.get().minusYears(CarryBackWindow.YEARS))) {
                        errors.add(ValidationError.of(
                                at + ".year", "must be one of the three years before the request's year"));
                    } else if (!seen.add(py)) {
                        errors.add(ValidationError.of(at + ".year", "must not duplicate another preceding year"));
                    }
                }
                if (entry.getPrecedingYears() != null
                        && !entry.getPrecedingYears().isEmpty()) {
                    errors.add(ValidationError.of(
                            at + ".precedingYears",
                            "must be empty: a preceding year carries no preceding years of its own"));
                }
                if (!entry.getLawChanges().equals(LawChanges.NONE)
                        && !entry.getLawChanges().equals(request.getLawChanges())) {
                    errors.add(ValidationError.of(
                            at + ".lawChanges", "must be left out or the request's: one law governs every year"));
                }
            }
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }
    }
}
