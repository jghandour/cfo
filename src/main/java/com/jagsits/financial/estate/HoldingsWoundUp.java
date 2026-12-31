package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * A holding's winding-up is in the taxation year (from its first day, which may be after January 1), and no distribution gives a share of it after that day: its shares
 * are cancelled at the end of the day. One that day comes first, the beneficiary holding the shares for the winding-up's
 * distribution (a convention, docs/model/estate-tax.md).
 */
@Documented
@Constraint(validatedBy = HoldingsWoundUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface HoldingsWoundUp {

    String message() default "must be in the taxation year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<HoldingsWoundUp, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null || request.getDistributions() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Optional<Year> year = request.getTrustType() == null ? Optional.empty() : request.findYear();
            var woundUp = new HashMap<String, LocalDate>();
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null || holding.getName() == null) {
                    continue;
                }
                var date = holding.findWindingUp().map(EstateIncomeTaxRequest.WindingUp::getDate);
                if (date.isEmpty()) {
                    continue;
                }
                woundUp.putIfAbsent(holding.getName(), date.get());
                if (year.isPresent() && !inTheTaxationYear(request, date.get())) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "holdings", i, "windingUp", "date");
                }
            }
            var distributions = request.getDistributions();
            for (int i = 0; i < distributions.size(); i++) {
                var distribution = distributions.get(i);
                if (distribution == null || distribution.getProperties() == null) {
                    continue;
                }
                var date = distribution.findDate();
                for (var property : distribution.getProperties()) {
                    var windingUp =
                            property == null || property.findShare().isEmpty() ? null : woundUp.get(property.getName());
                    if (windingUp != null && date.isPresent() && date.get().isAfter(windingUp)) {
                        violations.at("is after the holding's winding-up", "distributions", i, "date");
                    }
                }
            }
            return violations.none();
        }

        /**
         * From the taxation year's first day (the day after a graduated rate estate's 36 months or a lifetime
         * beneficiary's death that ended an earlier year in it) to its end.
         */
        private boolean inTheTaxationYear(EstateIncomeTaxRequest request, LocalDate date) {
            return request.taxYear(rules).contains(date);
        }
    }
}
