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
 * The business's sales of real property and of other capital assets, together, are parts of sales, so not more than it,
 * and its real property's capital property and sales to registrants parts of those. Reported on the part that takes
 * them past it.
 */
@Documented
@Constraint(validatedBy = SalesPartsWithinSales.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SalesPartsWithinSales {

    String message() default "must not be more than sales, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SalesPartsWithinSales, HstRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getSales() == null) {
                return true;
            }
            Money sales = request.getSales();
            Money realProperty = request.getRealPropertySales();
            Money capitalAssets = request.getCapitalAssetSales();
            context.disableDefaultConstraintViolation();
            if (realProperty != null && realProperty.isGreaterThan(sales)) {
                return report(context, context.getDefaultConstraintMessageTemplate(), "realPropertySales");
            }
            if (realProperty != null
                    && capitalAssets != null
                    && realProperty.plus(capitalAssets).isGreaterThan(sales)) {
                return report(
                        context,
                        "with realPropertySales, must not be more than sales, which includes both",
                        "capitalAssetSales");
            }
            Money capitalRealProperty = request.getCapitalRealPropertySales();
            if (realProperty != null
                    && capitalRealProperty != null
                    && capitalRealProperty.isGreaterThan(realProperty)) {
                return report(
                        context,
                        "must not be more than realPropertySales, which includes it",
                        "capitalRealPropertySales");
            }
            Money toRegistrants = request.getRealPropertySalesToRegistrants();
            if (realProperty != null && toRegistrants != null && toRegistrants.isGreaterThan(realProperty)) {
                return report(
                        context,
                        "must not be more than realPropertySales, which includes it",
                        "realPropertySalesToRegistrants");
            }
            return true;
        }

        private static boolean report(ConstraintValidatorContext context, String message, String field) {
            new Violations(context).at(message, field);
            return false;
        }
    }
}
