package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;

/**
 * What each instalment option reads, the federal one's and the province's own: option 1 (s. 157(1)(a)(i)) the estimate,
 * and only it; option 3 ((iii)) the second instalment base. The province's part is the corporation's province's, its
 * option chosen as the federal one where left out.
 */
@Documented
@Constraint(validatedBy = InstalmentOptionInputs.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface InstalmentOptionInputs {

    String message() default "must be given with the instalment option that reads it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<InstalmentOptionInputs, CorporateTaxYear> {

        private static final String PROVINCIAL = "provincialInstalments";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxYear c, ConstraintValidatorContext context) {
            if (c == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            refused(c).forEach(violations::at);
            return violations.none();
        }

        /** What the rule refuses of the year, each on its path from the year. */
        @SuppressWarnings("ConstantValue")
        static List<ValidationError> refused(CorporateTaxYear c) {
            var errors = new ArrayList<ValidationError>();
            var federal = c.findInstalmentOption().orElse(InstalmentOption.FIRST_INSTALMENT_BASE);
            estimate(federal, c.findEstimatedTax().isPresent(), "estimatedTax", errors);
            if (federal == InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES
                    && c.getOpening() != null
                    && c.getOpening().findSecondInstalmentBase().isEmpty()) {
                errors.add(ValidationError.of(
                        "opening.secondInstalmentBase",
                        "must be given: option 3 pays its first months by the second instalment base"));
            }
            var provincial = c.findProvincialInstalments();
            if (provincial.isEmpty()) {
                if (errors.isEmpty()) {
                    estimate(federal, false, PROVINCIAL + ".estimatedTax", errors);
                }
                return errors;
            }
            var part = provincial.get();
            if (c.getProvince() != null && part.province() != c.getProvince()) {
                errors.add(ValidationError.of(PROVINCIAL, "must be the corporation's province's, " + c.getProvince()));
                return errors;
            }
            var option = part.findInstalmentOption().orElse(federal);
            estimate(option, part.findEstimatedTax().isPresent(), PROVINCIAL + ".estimatedTax", errors);
            if (option == InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES
                    && c.getOpening() != null
                    && c.getOpening().findProvincialSecondInstalmentBase().isEmpty()) {
                errors.add(ValidationError.of(
                        "opening.provincialSecondInstalmentBase",
                        "must be given: the province's option 3 pays its first months by its second instalment base"));
            }
            return errors;
        }

        private static void estimate(
                InstalmentOption option, boolean estimated, String path, List<ValidationError> errors) {
            if (option == InstalmentOption.ESTIMATED_TAX && !estimated) {
                errors.add(ValidationError.of(path, "must be given: option 1 pays by the estimate"));
            } else if (option != InstalmentOption.ESTIMATED_TAX && estimated) {
                errors.add(ValidationError.of(path, "must be left out: only option 1 reads the estimate"));
            }
        }
    }
}
