package com.jagsits.financial.planning.household.projector;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitResponse;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse;
import java.util.function.BinaryOperator;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A person's overpayment, as a notice of redetermination shows it, of the benefits paid on a base year a rework
 * reassessed: what they were paid over what they are now entitled to (negative: what they are now owed), each benefit's
 * as its calculator works it out; a benefit with none left out.
 */
@Builder(toBuilder = true)
public record BenefitOverpayments(
        SalesTaxCreditsResponse.@Nullable Overpaid salesTaxCredits,
        ChildBenefitResponse.@Nullable Overpaid childBenefits)
        implements Deflatable<BenefitOverpayments> {

    public static final BenefitOverpayments NONE = BenefitOverpayments.builder().build();

    public BenefitOverpayments plus(BenefitOverpayments other) {
        return BenefitOverpayments.builder()
                .salesTaxCredits(either(salesTaxCredits, other.salesTaxCredits, SalesTaxCreditsResponse.Overpaid::plus))
                .childBenefits(either(childBenefits, other.childBenefits, ChildBenefitResponse.Overpaid::plus))
                .build();
    }

    /** What these are beyond {@code other}, each benefit's part by part. */
    public BenefitOverpayments minus(BenefitOverpayments other) {
        return plus(BenefitOverpayments.builder()
                .salesTaxCredits(
                        other.salesTaxCredits == null
                                ? null
                                : SalesTaxCreditsResponse.Overpaid.builder()
                                        .groceriesAndEssentials(other.salesTaxCredits
                                                .groceriesAndEssentials()
                                                .negate())
                                        .provincialBenefit(other.salesTaxCredits
                                                .provincialBenefit()
                                                .negate())
                                        .build())
                .childBenefits(
                        other.childBenefits == null
                                ? null
                                : ChildBenefitResponse.Overpaid.builder()
                                        .canadaChildBenefit(other.childBenefits
                                                .canadaChildBenefit()
                                                .negate())
                                        .childDisabilityBenefit(other.childBenefits
                                                .childDisabilityBenefit()
                                                .negate())
                                        .provincialChildBenefit(other.childBenefits
                                                .provincialChildBenefit()
                                                .negate())
                                        .build())
                .build());
    }

    /** What the next balance owes for them. */
    public Money total() {
        return (salesTaxCredits == null ? Money.ZERO : salesTaxCredits.total())
                .plus(childBenefits == null ? Money.ZERO : childBenefits.total());
    }

    @JsonIgnore
    public boolean isNone() {
        return (salesTaxCredits == null
                        || (salesTaxCredits.groceriesAndEssentials().isZero()
                                && salesTaxCredits.provincialBenefit().isZero()))
                && (childBenefits == null
                        || (childBenefits.canadaChildBenefit().isZero()
                                && childBenefits.childDisabilityBenefit().isZero()
                                && childBenefits.provincialChildBenefit().isZero()));
    }

    @Override
    public BenefitOverpayments deflate(Factor inflationFactor) {
        return BenefitOverpayments.builder()
                .salesTaxCredits(salesTaxCredits == null ? null : salesTaxCredits.deflate(inflationFactor))
                .childBenefits(childBenefits == null ? null : childBenefits.deflate(inflationFactor))
                .build();
    }

    private static <T> @Nullable T either(@Nullable T one, @Nullable T other, BinaryOperator<T> plus) {
        if (one == null) {
            return other;
        }
        return other == null ? one : plus.apply(one, other);
    }
}
