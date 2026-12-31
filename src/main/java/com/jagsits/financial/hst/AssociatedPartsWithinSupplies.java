package com.jagsits.financial.hst;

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

/**
 * The associates' sales of capital assets and of real property held for sale, together, and their supplies made in
 * Canada are parts of associatedSupplies, so not more than it. Each reported on the part.
 */
@Documented
@Constraint(validatedBy = AssociatedPartsWithinSupplies.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AssociatedPartsWithinSupplies {

    String message() default "must not be more than associatedSupplies, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AssociatedPartsWithinSupplies, HstRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getAssociatedSupplies() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            Money supplies = request.getAssociatedSupplies();
            Money capitalAssets = request.getAssociatedCapitalAssetSales();
            Money realProperty = request.getAssociatedRealPropertySales();
            var violations = new Violations(context);
            if (capitalAssets != null && capitalAssets.isGreaterThan(supplies)) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "associatedCapitalAssetSales");
            } else if (capitalAssets != null
                    && realProperty != null
                    && capitalAssets.plus(realProperty).isGreaterThan(supplies)) {
                violations.at(
                        "with associatedCapitalAssetSales, must not be more than associatedSupplies, which includes both",
                        "associatedRealPropertySales");
            }
            if (request.findAssociatedSuppliesInCanada()
                    .filter(inCanada -> inCanada.isGreaterThan(supplies))
                    .isPresent()) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "associatedSuppliesInCanada");
            }
            return violations.none();
        }
    }
}
