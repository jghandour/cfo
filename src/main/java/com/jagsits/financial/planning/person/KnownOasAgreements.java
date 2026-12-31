package com.jagsits.financial.planning.person;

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

/** Each agreement period's and period abroad's country is one whose agreement the pension reads. */
@Documented
@Constraint(validatedBy = KnownOasAgreements.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownOasAgreements {

    String message() default "must be {countries}: only the Canada-United States agreement is modelled";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<KnownOasAgreements, Taxpayer> {

        private final PensionRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Taxpayer person, ConstraintValidatorContext context) {
            if (person == null || person.findOas().isEmpty()) {
                return true;
            }
            var oas = person.findOas().get();
            var countries = rules.oasAgreementCountries();
            var credited = oas.getAgreementPeriods() == null
                    ? List.<String>of()
                    : oas.getAgreementPeriods().stream()
                            .map(p -> p == null || p.getCountry() == null ? "" : p.getCountry())
                            .toList();
            var abroad = oas.getPeriodsAbroad() == null
                    ? List.<String>of()
                    : oas.getPeriodsAbroad().stream()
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
                        .addPropertyNode("oas")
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
