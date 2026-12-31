package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The corporations to wind up are given where a holding passes to the estate (its {@code passesToTheEstate}); a request
 * whose every holding passes to the spouse or a spouse trust winds nothing up, so what only a wind-up reads is left out
 * of it: {@code windUpYear}, {@code corporations}, {@code windUpElections}, {@code subsidiariesWoundUp}, {@code
 * precedingYears} and {@code outsideAssociates} (a spouse holding's value is worked from atDeaths, F2, with their own).
 * Each on its own field.
 */
@Documented
@Constraint(validatedBy = CorporationsToWindUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CorporationsToWindUp {

    String message() default "must not be empty";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    String NOTHING_WOUND_UP = "must be left out: nothing is wound up";

    class Validator implements ConstraintValidator<CorporationsToWindUp, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null) {
                return true;
            }
            boolean estates = windsUp(request);
            var errors = new ArrayList<ValidationError>();
            if (estates) {
                if (request.getCorporations() != null
                        && request.getCorporations().isEmpty()) {
                    errors.add(ValidationError.of("corporations", "must not be empty"));
                }
            } else {
                if (request.findWindUpYear().isPresent()) {
                    errors.add(ValidationError.of("windUpYear", NOTHING_WOUND_UP));
                }
                given(request.getCorporations(), "corporations", errors);
                given(request.getWindUpElections(), "windUpElections", errors);
                given(request.getSubsidiariesWoundUp(), "subsidiariesWoundUp", errors);
                given(request.getPrecedingYears(), "precedingYears", errors);
                given(request.getOutsideAssociates(), "outsideAssociates", errors);
            }
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        /** Whether a holding passes to the estate, which winds its corporations up; none: nothing is wound up. */
        @SuppressWarnings("ConstantValue")
        static boolean windsUp(SharesAtDeathRequest request) {
            return request.getHoldings() != null
                    && request.getHoldings().stream().filter(Objects::nonNull).anyMatch(request::passesToTheEstate);
        }

        /** A list only the wind-ups read, refused given where nothing is wound up. */
        @SuppressWarnings("ConstantValue")
        private static void given(@Nullable List<?> list, String field, List<ValidationError> errors) {
            if (list != null && !list.isEmpty()) {
                errors.add(ValidationError.of(field, NOTHING_WOUND_UP));
            }
        }
    }
}
