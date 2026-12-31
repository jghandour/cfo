package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import lombok.RequiredArgsConstructor;

/**
 * In the year of the 18th or 70th birthday, CPP covers only the months from the one after the 18th birthday to the
 * month of the 70th (CPP Act ss. 12(1), 17, 19), so a pay gives them (pensionableMonths) or a birthDate to find them
 * from. Reported on pensionableMonths.
 */
@Documented
@Constraint(validatedBy = CppMonthsGiven.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CppMonthsGiven {

    String message() default "must not be null without a birthDate in the year of the 18th or 70th birthday";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Created by Spring's constraint validator factory, which injects the contribution tables. */
    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<CppMonthsGiven, PayPeriodRequest> {

        private final ContributionTables tables;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.findYear().isEmpty()
                    || request.findAge().isEmpty()
                    || request.getInflationRate() == null
                    || request.findPensionableMonths().isPresent()
                    || request.findBirthDate().isPresent()) {
                return true;
            }
            Year year = request.getYear();
            var ages = tables.cpp().forYear(year, InflationIndex.of(year, request.getInflationRate()));
            int age = request.getAge();
            if (!ages.contributionStartsAt(age) && !ages.contributionEndsAt(age)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "pensionableMonths");
            return false;
        }
    }
}
