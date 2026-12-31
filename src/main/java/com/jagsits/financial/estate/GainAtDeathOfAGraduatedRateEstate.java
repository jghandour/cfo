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
import lombok.RequiredArgsConstructor;

/**
 * A part's capitalGainAtDeathPerShare (s. 112(3.2)(a)(iii)) is a graduated rate estate's: the trust "is an
 * individual's graduated rate estate" in the year, its type that and the year ending within the 36 months (s. 248(1)
 * "graduated rate estate" (a)); and never with deemedDispositionGainPerShare, (3.3) applying "notwithstanding" (3.2).
 */
@Documented
@Constraint(validatedBy = GainAtDeathOfAGraduatedRateEstate.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface GainAtDeathOfAGraduatedRateEstate {

    String message() default "must be left out: s. 112(3.2)(a)(iii) reaches a graduated rate estate's shares alone";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<GainAtDeathOfAGraduatedRateEstate, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null || holding.getDividendsOnTheShares() == null) {
                    continue;
                }
                var parts = holding.getDividendsOnTheShares();
                for (int j = 0; j < parts.size(); j++) {
                    var part = parts.get(j);
                    if (part == null || part.findCapitalGainAtDeathPerShare().isEmpty()) {
                        continue;
                    }
                    if (!graduatedRateEstate(request)) {
                        violations.at(
                                context.getDefaultConstraintMessageTemplate(),
                                "holdings",
                                i,
                                "dividendsOnTheShares",
                                j,
                                "capitalGainAtDeathPerShare");
                    } else if (part.findDeemedDispositionGainPerShare().isPresent()) {
                        violations.at(
                                "must be left out with deemedDispositionGainPerShare: s. 112(3.3) applies",
                                "holdings",
                                i,
                                "dividendsOnTheShares",
                                j,
                                "capitalGainAtDeathPerShare");
                    }
                }
            }
            return violations.none();
        }

        /** Its type a graduated rate estate's, the year ending within its 36 months where they can be told. */
        @SuppressWarnings("ConstantValue")
        private boolean graduatedRateEstate(EstateIncomeTaxRequest request) {
            if (request.getTrustType() != EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE) {
                return false;
            }
            var death = request.findDateOfDeath();
            if (death.isEmpty() || request.findYear().isEmpty()) {
                return true;
            }
            return !request.getTaxYearEnd().isAfter(rules.lastDayAsGraduatedRateEstate(death.get()));
        }
    }
}
