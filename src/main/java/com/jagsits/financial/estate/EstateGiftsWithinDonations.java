package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Objects;

/**
 * An estate's gifts are claimed once among the deceased's returns and its T3s (s. 118.1(1) "total charitable gifts", "to
 * the extent it is not otherwise included", (c)(i)(C), (c)(ii)): what the year before deducted is of its donations, and
 * what a holder's final return may claim of them (their estateGifts) and its T3's claim are each of what the year before
 * left. Reported on the estate's donationsClaimedInYearBefore and donationsClaimed, and the final return's estateGifts.
 */
@Documented
@Constraint(validatedBy = EstateGiftsWithinDonations.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EstateGiftsWithinDonations {

    String message() default "must not be more than donations less donationsClaimedInYearBefore";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EstateGiftsWithinDonations, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getEstates() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var left = new HashMap<PersonId, Money>();
            var estates = request.getEstates();
            for (int i = 0; i < estates.size(); i++) {
                var estate = estates.get(i);
                if (estate == null
                        || estate.getDeceasedId() == null
                        || estate.getDonations() == null
                        || estate.getDonationsClaimedInYearBefore() == null) {
                    continue;
                }
                if (estate.getDonationsClaimedInYearBefore().isGreaterThan(estate.getDonations())) {
                    violations.at("must not be more than donations", "estates", i, "donationsClaimedInYearBefore");
                }
                Money yearBeforeLeft = estate.getDonations().minus(estate.getDonationsClaimedInYearBefore());
                left.putIfAbsent(estate.getDeceasedId(), yearBeforeLeft);
                if (estate.findDonationsClaimed()
                        .filter(claimed -> claimed.isGreaterThan(yearBeforeLeft))
                        .isPresent()) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "estates", i, "donationsClaimed");
                }
            }
            if (request.getHoldings() == null
                    || request.getFinalReturns() == null
                    || request.getFinalReturns().getPeople() == null) {
                return violations.none();
            }
            var holders = new HashSet<PersonId>();
            request.getHoldings().stream()
                    .filter(Objects::nonNull)
                    .map(SharesAtDeathCalculator.Holding::getHolderId)
                    .filter(Objects::nonNull)
                    .forEach(holders::add);
            var people = request.getFinalReturns().getPeople();
            for (int i = 0; i < people.size(); i++) {
                var person = people.get(i);
                if (person == null
                        || person.getEstateGifts() == null
                        || !holders.contains(person.getId())
                        || !person.getEstateGifts().isGreaterThan(left.getOrDefault(person.getId(), Money.ZERO))) {
                    continue;
                }
                violations.at(
                        "must not be more than the estate's donations less its donationsClaimedInYearBefore",
                        "finalReturns",
                        "people",
                        i,
                        "estateGifts");
            }
            return violations.none();
        }
    }
}
