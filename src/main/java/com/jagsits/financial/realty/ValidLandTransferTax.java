package com.jagsits.financial.realty;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;

/**
 * Validates conveyance date against the province's effective date, ensures any province-specific purchase details
 * match the request's province, and runs province-specific checks.
 */
@Documented
@Constraint(validatedBy = ValidLandTransferTax.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidLandTransferTax {

    String message() default "invalid land transfer tax request";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidLandTransferTax, LandTransferTaxRequest> {

        private final ByProvince<ProvincialLandTransferTax> provinces;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(LandTransferTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getProvince() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var province = provinces.get(request.getProvince());
            if (request.getDate() != null && request.getDate().isBefore(province.fromDate())) {
                violations.parameter("fromDate", province.fromDate()).at("must not be before {fromDate}", "date");
            }
            request.findProvincial().ifPresent(p -> {
                if (p.province() != request.getProvince()) {
                    violations
                            .parameter("province", request.getProvince())
                            .at("must match province {province}", "provincial");
                }
            });
            province.validate(request, violations);
            return violations.none();
        }
    }
}
