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

/**
 * Each agreement period's country, and each period abroad's, is one whose agreement the pension reads
 * (reference/oas/agreements.json). Reported on agreementPeriods[i].country or periodsAbroad[i].country.
 */
@Documented
@Constraint(validatedBy = KnownAgreements.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownAgreements {

    String message() default "must be {countries}: only the Canada-United States agreement is modelled";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<KnownAgreements, OasEstimateRequest> {

        private final OasRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OasEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var countries =
                    rules.agreements().stream().map(OasRules.Agreement::country).toList();
            var credited = request.getAgreementPeriods() == null
                    ? List.<String>of()
                    : request.getAgreementPeriods().stream()
                            .map(p -> p == null || p.getCountry() == null ? "" : p.getCountry())
                            .toList();
            var abroad = request.getPeriodsAbroad() == null
                    ? List.<String>of()
                    : request.getPeriodsAbroad().stream()
                            .map(p -> p == null ? "" : p.findCountry().orElse(""))
                            .toList();
            boolean valid = report(context, countries, credited, "agreementPeriods", true);
            return report(context, countries, abroad, "periodsAbroad", valid) && valid;
        }

        private static boolean report(
                ConstraintValidatorContext context,
                List<String> countries,
                List<String> given,
                String list,
                boolean validSoFar) {
            boolean valid = true;
            for (int i = 0; i < given.size(); i++) {
                String country = given.get(i);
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
                        .addPropertyNode(list)
                        .addPropertyNode("country")
                        .inIterable()
                        .atIndex(i)
                        .addConstraintViolation();
            }
            return valid;
        }
    }
}
