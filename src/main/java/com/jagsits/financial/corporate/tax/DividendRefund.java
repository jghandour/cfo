package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;

/**
 * The dividend refund on the taxable dividends paid (T2 line 784, s. 129(1)), from the RDTOH at the year end, and the
 * accounts it leaves.
 *
 * @param recovery the taxable dividends that would recover what's left of each account
 */
@Builder(toBuilder = true)
record DividendRefund(
        DividendRefundLines refund,
        RdtohRecovery recovery,
        NotionalAccountYear eligibleRdtoh,
        NotionalAccountYear nonEligibleRdtoh) {

    DividendRefund {
        requireNonNull(refund);
        requireNonNull(recovery);
        requireNonNull(eligibleRdtoh);
        requireNonNull(nonEligibleRdtoh);
    }

    static DividendRefund of(Fraction refundRate, Dividends paid, RefundableDividendTaxOnHand rdtoh) {
        var refund = DividendRefundLines.on(
                paid.eligible(), paid.nonEligible(), rdtoh.eligible(), rdtoh.nonEligible(), refundRate);
        Money fromNonEligible = refund.nonEligible();
        Money fromEligible = refund.fromEligibleRdtoh();
        return DividendRefund.builder()
                .refund(refund)
                .recovery(recovery(
                        rdtoh.eligible().minus(fromEligible),
                        rdtoh.nonEligible().minus(fromNonEligible),
                        refundRate))
                .eligibleRdtoh(NotionalAccountYear.of(rdtoh.eligibleOpening(), rdtoh.eligibleAdded(), fromEligible))
                .nonEligibleRdtoh(
                        NotionalAccountYear.of(rdtoh.nonEligibleOpening(), rdtoh.nonEligibleAdded(), fromNonEligible))
                .build();
    }

    /** The taxable dividends whose refund (s. 129(1)) would take what's left of each account. */
    static RdtohRecovery recovery(Money eligibleRdtoh, Money nonEligibleRdtoh, Fraction refundRate) {
        return RdtohRecovery.builder()
                .eligible(toRecover(eligibleRdtoh, refundRate))
                .nonEligible(toRecover(nonEligibleRdtoh, refundRate))
                .build();
    }

    private static Money toRecover(Money left, Fraction refundRate) {
        return left.dividedBy(refundRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
