package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * T2 page 7's refundable dividend tax on hand, as the return writes it beside each account's year: last year's balance,
 * what a subsidiary wound up into it brought, last year's refund, and the year end's balance before this year's refund.
 * Each the figure the account's year is worked from, in whole dollars.
 */
@Builder(toBuilder = true)
public record RefundableDividendTaxOnHandLines(
        @FormLine(
                form = Form.T2,
                line = "520",
                name = "ERDTOH at the end of the previous tax year",
                precision = Precision.DOLLARS)
        Money erdtohAtEndOfPreviousYear,

        @FormLine(
                form = Form.T2,
                line = "525",
                name = "Net ERDTOH transferred on an amalgamation or the wind-up of a subsidiary",
                precision = Precision.DOLLARS)
        Money netErdtohTransferred,

        @FormLine(
                form = Form.T2,
                line = "570",
                name = "ERDTOH dividend refund for the previous tax year",
                precision = Precision.DOLLARS)
        Money erdtohDividendRefundForPreviousYear,

        @FormLine(
                form = Form.T2,
                line = "530",
                name = "Eligible refundable dividend tax on hand at the end of the year",
                precision = Precision.DOLLARS)
        Money erdtohAtEndOfYear,

        @FormLine(
                form = Form.T2,
                line = "535",
                name = "NERDTOH at the end of the previous tax year",
                precision = Precision.DOLLARS)
        Money nerdtohAtEndOfPreviousYear,

        @FormLine(
                form = Form.T2,
                line = "540",
                name = "Net NERDTOH transferred on an amalgamation or the wind-up of a subsidiary",
                precision = Precision.DOLLARS)
        Money netNerdtohTransferred,

        @FormLine(
                form = Form.T2,
                line = "575",
                name = "NERDTOH dividend refund for the previous tax year",
                precision = Precision.DOLLARS)
        Money nerdtohDividendRefundForPreviousYear,

        @FormLine(
                form = Form.T2,
                line = "545",
                name = "Non-eligible refundable dividend tax on hand at the end of the year",
                precision = Precision.DOLLARS)
        Money nerdtohAtEndOfYear)
        implements Deflatable<RefundableDividendTaxOnHandLines> {

    public RefundableDividendTaxOnHandLines {
        requireNonNull(erdtohAtEndOfPreviousYear);
        requireNonNull(netErdtohTransferred);
        requireNonNull(erdtohDividendRefundForPreviousYear);
        requireNonNull(erdtohAtEndOfYear);
        requireNonNull(nerdtohAtEndOfPreviousYear);
        requireNonNull(netNerdtohTransferred);
        requireNonNull(nerdtohDividendRefundForPreviousYear);
        requireNonNull(nerdtohAtEndOfYear);
    }

    /**
     * The lines of {@code rdtoh}, the year's accounts before its refund, from the last return as {@code opening} carries
     * it: lines 520 and 535 its year-end balances (that return's 530 and 545), 570 and 575 its refunds, each as written.
     */
    static RefundableDividendTaxOnHandLines of(Opening opening, RefundableDividendTaxOnHand rdtoh) {
        return RefundableDividendTaxOnHandLines.builder()
                .erdtohAtEndOfPreviousYear(opening.getNotional().eligibleRdtoh().roundedToDollar())
                .netErdtohTransferred(rdtoh.eligibleAdditions().transferred())
                .erdtohDividendRefundForPreviousYear(
                        opening.getDividendRefundFromEligibleRdtoh().roundedToDollar())
                .erdtohAtEndOfYear(rdtoh.eligible())
                .nerdtohAtEndOfPreviousYear(
                        opening.getNotional().nonEligibleRdtoh().roundedToDollar())
                .netNerdtohTransferred(rdtoh.nonEligibleAdditions().transferred())
                .nerdtohDividendRefundForPreviousYear(
                        opening.getDividendRefundFromNonEligibleRdtoh().roundedToDollar())
                .nerdtohAtEndOfYear(rdtoh.nonEligible())
                .build();
    }

    @Override
    public RefundableDividendTaxOnHandLines deflate(Factor inflationFactor) {
        return toBuilder()
                .erdtohAtEndOfPreviousYear(erdtohAtEndOfPreviousYear.deflate(inflationFactor))
                .netErdtohTransferred(netErdtohTransferred.deflate(inflationFactor))
                .erdtohDividendRefundForPreviousYear(erdtohDividendRefundForPreviousYear.deflate(inflationFactor))
                .erdtohAtEndOfYear(erdtohAtEndOfYear.deflate(inflationFactor))
                .nerdtohAtEndOfPreviousYear(nerdtohAtEndOfPreviousYear.deflate(inflationFactor))
                .netNerdtohTransferred(netNerdtohTransferred.deflate(inflationFactor))
                .nerdtohDividendRefundForPreviousYear(nerdtohDividendRefundForPreviousYear.deflate(inflationFactor))
                .nerdtohAtEndOfYear(nerdtohAtEndOfYear.deflate(inflationFactor))
                .build();
    }
}
