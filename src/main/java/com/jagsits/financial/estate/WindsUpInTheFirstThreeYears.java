package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The wind-up is within the estate's first three taxation years, where its legal representative's loss on the shares
 * carries back to the final return (s. 164(6)). Each is the period the estate's accounts are made up for (s.
 * 249(1)(b)), the first beginning at the death, none more than twelve months (s. 249(5)): so the third ends within
 * thirty-six months of the death, by the year three years on, but for a death on January 1 (any of the year's
 * deceased's) by the December 31 two years on. Reported on windUpYear.
 */
@Documented
@Constraint(validatedBy = WindsUpInTheFirstThreeYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WindsUpInTheFirstThreeYears {

    String message() default
            "must be within the estate's first three taxation years: the year of death to three years on";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WindsUpInTheFirstThreeYears, SharesAtDeathRequest> {

        @Override
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            //noinspection ConstantValue
            if (request == null
                    || request.findYear().isEmpty()
                    || request.findWindUpYear().isEmpty()
                    || !request.givesItsDeaths()) {
                return true;
            }
            var year = request.getYear();
            var windUp = request.getWindUpYear();
            boolean inYears = !windUp.isBefore(year) && !windUp.isAfter(year.plusYears(3));
            if (inYears
                    && !windUp.isAfter(
                            request.firstEstatesThirdTaxationYearEnds().orElse(year.plusYears(3)))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .at(
                            inYears
                                    ? "must be within the estate's first three taxation years: a death on January 1"
                                            + " has them end by the December 31 two years on"
                                    : context.getDefaultConstraintMessageTemplate(),
                            "windUpYear");
            return false;
        }
    }
}
