package com.jagsits.financial.corporate.tax;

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
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A subsidiary's payout part is given either as a rate ({@code payoutShare}) or as share counts ({@code shares} and
 * {@code issuedShares}, both together, {@code shares <= issuedShares}), never both.
 */
@Documented
@Constraint(validatedBy = SubsidiaryShareRatio.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SubsidiaryShareRatio {

    String message() default "invalid share ratio";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SubsidiaryShareRatio, Subsidiary> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Subsidiary subsidiary, ConstraintValidatorContext context) {
            if (subsidiary == null) {
                return true;
            }
            var rate = subsidiary.findPayoutShare().orElse(null);
            BigDecimal shares = subsidiary.findShares().orElse(null);
            BigDecimal issuedShares = subsidiary.findIssuedShares().orElse(null);
            if (shares == null && issuedShares == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (rate != null) {
                violations.at("cannot be given beside payoutShare", shares != null ? "shares" : "issuedShares");
                return false;
            }
            if (shares == null) {
                violations.at("must be given with issuedShares", "shares");
                return false;
            }
            if (issuedShares == null) {
                violations.at("must be given with shares", "issuedShares");
                return false;
            }
            if (issuedShares.signum() > 0 && shares.compareTo(issuedShares) > 0) {
                violations.at("must not exceed issuedShares", "shares");
                return false;
            }
            return true;
        }
    }
}
