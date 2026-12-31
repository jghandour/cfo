package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.RoundingMode;

/**
 * Its election by original dividend is of its eligible dividends: the dividends add up to no more than those it paid
 * (Schedule 55 line 150, s. 89(1) "excessive eligible dividend designation" (a)'s A), each claim no more than its
 * dividend ((a)(i), (ii)); given with line 180, the claims add up to it (the amounts claimed under s. 185.1(2)), as
 * the line has it written (to the dollar: the claims are amounts at the cent, the line in dollars); given alone, line
 * 180 is their total. A claim past its own excessive designation isn't refused: (a)(ii) takes it to that.
 */
@Documented
@Constraint(validatedBy = ElectionClaimsAddUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ElectionClaimsAddUp {

    String message() default "must be the total claimed in excessiveDesignationClaims";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ElectionClaimsAddUp, CorporateTaxYear> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxYear c, ConstraintValidatorContext context) {
            if (c == null
                    || c.getExcessiveDesignationClaims() == null
                    || c.getExcessiveDesignationClaims().isEmpty()
                    || c.getExcessiveDesignationClaims().stream()
                            .anyMatch(d -> d == null || d.getClaimed() == null || d.getEligibleDividend() == null)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var claims = c.getExcessiveDesignationClaims();
            for (int k = 0; k < claims.size(); k++) {
                if (claims.get(k).getClaimed().isGreaterThan(claims.get(k).getEligibleDividend())) {
                    violations.at(
                            "must not be more than its eligibleDividend", "excessiveDesignationClaims", k, "claimed");
                }
            }
            Money dividends = claims.stream()
                    .map(ExcessiveDesignationClaim::getEligibleDividend)
                    .collect(Money.summing());
            if (c.getDividendsPaid() != null
                    && dividends.isGreaterThan(c.getDividendsPaid().eligible())) {
                violations.at(
                        "their eligibleDividend must add up to no more than dividendsPaid.eligible",
                        "excessiveDesignationClaims");
            }
            Money claimed =
                    claims.stream().map(ExcessiveDesignationClaim::getClaimed).collect(Money.summing());
            if (c.getExcessiveDesignationElected() != null
                    && c.getExcessiveDesignationElected().isGreaterThan(Money.ZERO)
                    && claimed.compareTo(c.getExcessiveDesignationElected()) != 0
                    && claimed.roundedTo(Money.of(1), RoundingMode.HALF_UP)
                                    .compareTo(c.getExcessiveDesignationElected())
                            != 0) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "excessiveDesignationElected");
            }
            return violations.none();
        }
    }
}
