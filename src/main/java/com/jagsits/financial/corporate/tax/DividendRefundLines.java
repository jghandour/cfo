package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;
import lombok.With;

/**
 * The dividend refund (T2 page 7, s. 129(1)(a)): on eligible dividends from the eligible RDTOH, on the others from
 * the non-eligible RDTOH, then from what the eligible dividends left of the eligible RDTOH.
 *
 * @param eligible              on eligible dividends, from the eligible RDTOH (s. 129(1)(a)(i))
 * @param nonEligible           on the other taxable dividends, from the non-eligible RDTOH (s. 129(1)(a)(ii)(A))
 * @param additionalNonEligible on the other taxable dividends past the non-eligible RDTOH, from what's left of the
 *                              eligible RDTOH (s. 129(1)(a)(ii)(B))
 */
@With
@Builder(toBuilder = true)
public record DividendRefundLines(
        @FormLine(form = Form.T2, line = "CC", name = "Eligible dividend refund", precision = Precision.DOLLARS)
        Money eligible,

        @FormLine(form = Form.T2, line = "FF", name = "Non-eligible dividend refund", precision = Precision.DOLLARS)
        Money nonEligible,

        @FormLine(
                form = Form.T2,
                line = "II",
                name = "Additional non-eligible dividend refund",
                precision = Precision.DOLLARS)
        Money additionalNonEligible)
        implements Deflatable<DividendRefundLines> {

    public DividendRefundLines {
        requireNonNull(eligible);
        requireNonNull(nonEligible);
        requireNonNull(additionalNonEligible);
    }

    /** The refund on dividends paid, by the RDTOH at the year end (s. 129(1)(a); T2 amounts AA to II). */
    public static DividendRefundLines on(
            Money eligibleDividends,
            Money nonEligibleDividends,
            Money eligibleRdtoh,
            Money nonEligibleRdtoh,
            Fraction refundRate) {
        Money eligiblePaid = eligibleDividends.roundedToDollar();
        Money nonEligiblePaid =
                eligibleDividends.plus(nonEligibleDividends).roundedToDollar().minus(eligiblePaid);
        Money eligible = eligiblePaid
                .times(refundRate)
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)
                .min(eligibleRdtoh);
        Money nonEligibleWanted = nonEligiblePaid.times(refundRate).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money nonEligible = nonEligibleWanted.min(nonEligibleRdtoh);
        return builder()
                .eligible(eligible)
                .nonEligible(nonEligible)
                .additionalNonEligible(nonEligibleWanted.minus(nonEligible).min(eligibleRdtoh.minus(eligible)))
                .build();
    }

    /** What the refund takes from the eligible RDTOH. */
    public Money fromEligibleRdtoh() {
        return eligible.plus(additionalNonEligible);
    }

    @JsonProperty
    @FormLine(form = Form.T2, line = "784", name = "Dividend refund", precision = Precision.DOLLARS)
    public Money total() {
        return eligible.plus(nonEligible).plus(additionalNonEligible);
    }

    @Override
    public DividendRefundLines deflate(Factor inflationFactor) {
        return DividendRefundLines.builder()
                .eligible(eligible.deflate(inflationFactor))
                .nonEligible(nonEligible.deflate(inflationFactor))
                .additionalNonEligible(additionalNonEligible.deflate(inflationFactor))
                .build();
    }
}
