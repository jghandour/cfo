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

/**
 * What the deceased's last two returns deducted of the estate's gifts is of its gifts (s. 118.1(1) "total charitable
 * gifts" (c)(i)(C)), and only a graduated rate estate may allocate donations to them (s. 118.1(5.1)). Reported on
 * donationsClaimedByTheDeceased.
 */
@Documented
@Constraint(validatedBy = DonationsClaimedByTheDeceasedWithinDonations.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DonationsClaimedByTheDeceasedWithinDonations {

    String message() default "must not be more than donations";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator
            implements ConstraintValidator<DonationsClaimedByTheDeceasedWithinDonations, EstateIncomeTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getDonationsClaimedByTheDeceased() == null) {
                return true;
            }
            var byTheDeceased = request.getDonationsClaimedByTheDeceased();
            var trustType = request.getTrustType();
            if (trustType != null
                    && trustType != EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE
                    && byTheDeceased.isPositive()) {
                context.disableDefaultConstraintViolation();
                new Violations(context)
                        .at(
                                "must be 0: only a graduated rate estate may allocate donations to the deceased"
                                        + " (s. 118.1(5.1))",
                                "donationsClaimedByTheDeceased");
                return false;
            }
            if (request.getDonations() == null || !byTheDeceased.isGreaterThan(request.getDonations())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "donationsClaimedByTheDeceased");
            return false;
        }
    }
}
