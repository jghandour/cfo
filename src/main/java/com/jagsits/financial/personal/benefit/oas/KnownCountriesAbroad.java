package com.jagsits.financial.personal.benefit.oas;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * Each period abroad in the facts names no country but one whose agreement the OAS reads (reference/oas/agreements.json):
 * no other country's agreement is in scope (docs/model/README.md, Scope), and the GIS reads none. Reported on
 * personalInformation.periodsAbroad[i].country or spouseInformation's.
 */
@Documented
@Constraint(validatedBy = KnownCountriesAbroad.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownCountriesAbroad {

    String message() default "must be {countries}: only the Canada-United States agreement is modelled";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<KnownCountriesAbroad, GisRequest> {

        private final OasRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(GisRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var countries =
                    rules.agreements().stream().map(OasRules.Agreement::country).toList();
            boolean valid = report(
                    context, countries, request.findPersonalInformation().orElse(null), "personalInformation", true);
            return report(context, countries, request.findSpouseInformation().orElse(null), "spouseInformation", valid)
                    && valid;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean report(
                ConstraintValidatorContext context,
                List<String> countries,
                GisRequest.@Nullable PersonalInformation facts,
                String whose,
                boolean validSoFar) {
            if (facts == null || facts.getPeriodsAbroad() == null) {
                return true;
            }
            var abroad = facts.getPeriodsAbroad().stream()
                    .map(p -> p == null ? "" : p.findCountry().orElse(""))
                    .toList();
            boolean valid = true;
            for (int i = 0; i < abroad.size(); i++) {
                String country = abroad.get(i);
                if (country.isEmpty() || countries.contains(country)) {
                    continue;
                }
                if (valid && validSoFar) {
                    context.disableDefaultConstraintViolation();
                }
                valid = false;
                context.unwrap(HibernateConstraintValidatorContext.class)
                        .addMessageParameter("countries", String.join(", ", countries))
                        .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                        .addPropertyNode(whose)
                        .addPropertyNode("periodsAbroad")
                        .addPropertyNode("country")
                        .inIterable()
                        .atIndex(i)
                        .addConstraintViolation();
            }
            return valid;
        }
    }
}
