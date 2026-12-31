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
 * Schedule 3's Part IV lines (Part 2) and the taxable dividends paid that qualify for a dividend refund (Part 3).
 *
 * @param partIVBeforeDeductions   2A: on every taxable dividend received, portfolio and connected
 * @param lossReduction            2D: 38 1/3% of the non-capital losses claimed to reduce it
 * @param partIVTax                360: what's payable (T2 line 712)
 * @param connectedToEligibleRdtoh 2G: of the connected payers' Part IV, what goes to the eligible RDTOH
 * @param portfolioToEligibleRdtoh 2J: the Part IV on eligible dividends from corporations it isn't connected with
 */
@Builder(toBuilder = true)
public record T2Schedule3Lines(
        @FormLine(
                form = Form.T2_SCHEDULE_3,
                line = "2A",
                name = "Part IV tax on dividends received before deductions",
                precision = Precision.DOLLARS)
        Money partIVBeforeDeductions,

        @FormLine(
                form = Form.T2_SCHEDULE_3,
                line = "2D",
                name = "Losses applied against Part IV tax at 38 1/3%",
                precision = Precision.DOLLARS)
        Money lossReduction,

        @FormLine(form = Form.T2_SCHEDULE_3, line = "360", name = "Part IV tax payable", precision = Precision.DOLLARS)
        Money partIVTax,

        @FormLine(
                form = Form.T2_SCHEDULE_3,
                line = "2G",
                name = "Part IV tax payable on taxable dividends received from connected corporations",
                precision = Precision.DOLLARS)
        Money connectedToEligibleRdtoh,

        @FormLine(
                form = Form.T2_SCHEDULE_3,
                line = "2J",
                name = "Part IV tax payable on taxable dividends received from non-connected corporations",
                precision = Precision.DOLLARS)
        Money portfolioToEligibleRdtoh,

        @FormLine(
                form = Form.T2_SCHEDULE_3,
                line = "460",
                name = "Total taxable dividends paid in the tax year that qualify for a dividend refund",
                precision = Precision.DOLLARS)
        Money taxableDividendsPaid,

        @FormLine(
                form = Form.T2_SCHEDULE_3,
                line = "465",
                name = "Total eligible dividends paid in the tax year",
                precision = Precision.DOLLARS)
        Money eligibleDividendsPaid)
        implements Deflatable<T2Schedule3Lines> {

    public T2Schedule3Lines {
        requireNonNull(partIVBeforeDeductions);
        requireNonNull(lossReduction);
        requireNonNull(partIVTax);
        requireNonNull(connectedToEligibleRdtoh);
        requireNonNull(portfolioToEligibleRdtoh);
        requireNonNull(taxableDividendsPaid);
        requireNonNull(eligibleDividendsPaid);
    }

    @Override
    public T2Schedule3Lines deflate(Factor inflationFactor) {
        return builder()
                .partIVBeforeDeductions(partIVBeforeDeductions.deflate(inflationFactor))
                .lossReduction(lossReduction.deflate(inflationFactor))
                .partIVTax(partIVTax.deflate(inflationFactor))
                .connectedToEligibleRdtoh(connectedToEligibleRdtoh.deflate(inflationFactor))
                .portfolioToEligibleRdtoh(portfolioToEligibleRdtoh.deflate(inflationFactor))
                .taxableDividendsPaid(taxableDividendsPaid.deflate(inflationFactor))
                .eligibleDividendsPaid(eligibleDividendsPaid.deflate(inflationFactor))
                .build();
    }
}
