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
 * The gifts claimed are at most those the estate has, less what the deceased's last two returns deducted of them (s.
 * 118.1(1) "total charitable gifts", "to the extent it is not otherwise included"). Its limit of 75% of net income is
 * the return's, which takes the claim up to it (s. 118.1(3), "such amount as the individual claims not exceeding").
 * Reported on donationsClaimed; checked once the rest of the request is valid.
 */
@Documented
@Constraint(validatedBy = DonationsClaimedWithinLimit.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DonationsClaimedWithinLimit {

    String message() default "must not be more than donations less donationsClaimedByTheDeceased";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DonationsClaimedWithinLimit, EstateIncomeTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            var claimed = request == null ? null : request.getDonationsClaimed();
            if (claimed == null
                    || request.getDonations() == null
                    || request.getDonationsClaimedByTheDeceased() == null
                    || !claimed.isGreaterThan(
                            request.getDonations().minus(request.getDonationsClaimedByTheDeceased()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "donationsClaimed");
            return false;
        }
    }
}
