package com.jagsits.financial.personal.attribution;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A loan's beneficiaries, each named once, and their income of their payouts, each named once among theirs: the part s. 74.1 applies to is given or worked from D, not both,
 * and either is at most their payouts outside split income in their attribution periods (s. 74.5(13) leaves split
 * income out of D, and s. 74.1 reaches no income outside the period); in those periods, the lender is resident and a
 * spouse or minor child related to them (s. 74.1, s. 251(2)); a payout gives its two shares together or neither, and with
 * D its part from the loan's property is of its part from all the property s. 74.3 reaches.
 */
@Documented
@Constraint(validatedBy = BeneficiariesPayouts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface BeneficiariesPayouts {

    /** Unused: each violation carries its own. */
    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BeneficiariesPayouts, SpousalAttributionRequest.Loan> {

        private static final String BEYOND_THE_PAYOUTS =
                "is more than the beneficiary's payouts outside split income in their attribution periods";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SpousalAttributionRequest.Loan loan, ConstraintValidatorContext context) {
            if (loan == null || loan.getBeneficiariesIncome() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var beneficiaries = loan.getBeneficiariesIncome();
            var names = new HashSet<String>();
            for (int j = 0; j < beneficiaries.size(); j++) {
                var beneficiary = beneficiaries.get(j);
                if (beneficiary == null) {
                    continue;
                }
                if (beneficiary.getBeneficiary() != null && !names.add(beneficiary.getBeneficiary())) {
                    violations.at("names a beneficiary twice", "beneficiariesIncome", j, "beneficiary");
                }
                beneficiary(beneficiary, j, violations);
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void beneficiary(
                SpousalAttributionRequest.BeneficiaryIncome beneficiary, int j, Violations violations) {
            Money deemed = beneficiary.getDeemedIncomeFromTheProperty();
            Money given = beneficiary.getAttributedBySection74Point1();
            if (isPositive(deemed) && isPositive(given)) {
                violations.at(
                        "is given with attributedBySection74Point1: the part s. 74.1 applies to is one or the other",
                        "beneficiariesIncome",
                        j,
                        "deemedIncomeFromTheProperty");
            }
            var payouts = beneficiary.getPayouts();
            if (payouts == null || beneficiary.getAttributionPeriods() == null) {
                return;
            }
            Money inThePeriods = inThePeriods(beneficiary, payouts);
            if (deemed != null && deemed.isGreaterThan(inThePeriods)) {
                violations.at(BEYOND_THE_PAYOUTS, "beneficiariesIncome", j, "deemedIncomeFromTheProperty");
            }
            if (given != null && given.isGreaterThan(inThePeriods)) {
                violations.at(BEYOND_THE_PAYOUTS, "beneficiariesIncome", j, "attributedBySection74Point1");
            }
            var names = new HashSet<String>();
            for (int k = 0; k < payouts.size(); k++) {
                var payout = payouts.get(k);
                if (payout == null) {
                    continue;
                }
                if (payout.getPayout() != null && !names.add(payout.getPayout())) {
                    violations.at("names a payout twice", "beneficiariesIncome", j, "payouts", k, "payout");
                }
                payout(beneficiary, payout, isPositive(deemed), j, k, violations);
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void payout(
                SpousalAttributionRequest.BeneficiaryIncome beneficiary,
                SpousalAttributionRequest.Payout payout,
                boolean withDeemed,
                int j,
                int k,
                Violations violations) {
            if (payout.getDate() != null && beneficiary.within(payout.getDate())) {
                String inThePeriod = "is false for a payout in the beneficiary's attribution periods";
                if (!payout.isLenderResident()) {
                    violations.at(inThePeriod, "beneficiariesIncome", j, "payouts", k, "lenderResident");
                }
                if (!payout.isNotDealingAtArmsLength()) {
                    violations.at(inThePeriod, "beneficiariesIncome", j, "payouts", k, "notDealingAtArmsLength");
                }
            }
            Rate loans = payout.findFromPropertyShare().orElse(null);
            Rate reached = payout.findFromTheLentOrTransferredPropertyShare().orElse(null);
            if ((loans == null) != (reached == null)) {
                violations.at(
                        "is given without fromTheLentOrTransferredPropertyShare, or left out with it",
                        "beneficiariesIncome",
                        j,
                        "payouts",
                        k,
                        "fromPropertyShare");
            } else if (withDeemed && loans != null && loans.compareTo(reached) > 0) {
                violations.at(
                        "is more than the payout's fromTheLentOrTransferredPropertyShare with"
                                + " deemedIncomeFromTheProperty",
                        "beneficiariesIncome",
                        j,
                        "payouts",
                        k,
                        "fromPropertyShare");
            }
        }

        @SuppressWarnings("ConstantValue")
        private static Money inThePeriods(
                SpousalAttributionRequest.BeneficiaryIncome beneficiary,
                List<SpousalAttributionRequest.Payout> payouts) {
            Money total = Money.ZERO;
            for (var payout : payouts) {
                if (payout != null
                        && payout.getAmount() != null
                        && payout.getDate() != null
                        && beneficiary.inThePeriods(payout)) {
                    total = total.plus(payout.getAmount());
                }
            }
            return total;
        }

        private static boolean isPositive(@Nullable Money amount) {
            return amount != null && amount.isPositive();
        }
    }
}
