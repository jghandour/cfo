package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import lombok.With;

/**
 * Part IV tax: on portfolio dividends (from corporations it isn't connected with), and on dividends from a
 * connected corporation its share of that payer's dividend refund.
 *
 * @param portfolioDividends line 1G: the total of column 275 on the rows of payers it isn't connected with
 * @param connected          each connected payer's row of Schedule 3's Part 1: the dividends received from it and
 *                           the tax on them, its dividend refund × their share of the taxable dividends it paid
 * @param portfolio          each payer it isn't connected with, its row of Part 1 (column 205 blank)
 */
@With
@Builder(toBuilder = true)
public record PartIVTax(
        @Statute(act = Act.INCOME_TAX_ACT, section = "186(1)(a)", name = "Part IV tax on portfolio dividends")
        Money portfolioDividends,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "186(1)(b)",
                name = "Part IV tax on dividends from connected corporations")
        Map<CorporationId, Connected> connected,

        @Statute(act = Act.INCOME_TAX_ACT, section = "186(1)(a)", name = "Part IV tax on portfolio dividends")
        Map<CorporationId, Portfolio> portfolio,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "186(1)(c)",
                name = "Part IV reduced by non-capital losses claimed")
        Money lossReduction)
        implements Deflatable<PartIVTax> {

    public static PartIVTaxBuilder builder() {
        return new PartIVTaxBuilder().connected(Map.of());
    }

    public PartIVTax {
        requireNonNull(portfolioDividends);
        connected = Maps.copyOf(connected);
        portfolio = Collections.unmodifiableMap(new LinkedHashMap<>(portfolio));
        requireNonNull(lossReduction);
    }

    /** Before the losses claimed against it (Schedule 3's 2A). */
    public Money beforeDeductions() {
        Money total = portfolioDividends;
        for (var payer : connected.values()) {
            total = total.plus(payer.partIV());
        }
        return total;
    }

    /** What's payable: less 38 1/3% of the non-capital losses claimed against it, nil at least (line 360). */
    public Money total() {
        return beforeDeductions().minus(lossReduction).atLeastZero();
    }

    @Override
    public PartIVTax deflate(Factor inflationFactor) {
        return PartIVTax.builder()
                .portfolioDividends(portfolioDividends.deflate(inflationFactor))
                .connected(Deflatable.deflateEach(connected, inflationFactor))
                .portfolio(Deflatable.deflateEach(portfolio, inflationFactor))
                .lossReduction(lossReduction.deflate(inflationFactor))
                .build();
    }

    /**
     * A row of Schedule 3's Part 1 for dividends from a payer it isn't connected with: the taxable dividends
     * received (column 240), the eligible ones among them (242) and the Part IV tax on them, 38 1/3% of column 240
     * (275, s. 186(1)(a)); column 280 is the connected payers' alone.
     */
    @Builder(toBuilder = true)
    public record Portfolio(
            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "240",
                    name = "Taxable dividends deductible from taxable income under section 112",
                    precision = Precision.DOLLARS)
            Money taxableDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "242",
                    name = "Eligible dividends included under column 240",
                    precision = Precision.DOLLARS)
            Money eligibleDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "275",
                    name = "Part IV tax before deductions",
                    precision = Precision.DOLLARS)
            Money partIV)
            implements Deflatable<Portfolio> {

        public Portfolio {
            requireNonNull(taxableDividends);
            requireNonNull(eligibleDividends);
            requireNonNull(partIV);
        }

        Portfolio plus(Portfolio other) {
            return builder()
                    .taxableDividends(taxableDividends.plus(other.taxableDividends))
                    .eligibleDividends(eligibleDividends.plus(other.eligibleDividends))
                    .partIV(partIV.plus(other.partIV))
                    .build();
        }

        @Override
        public Portfolio deflate(Factor inflationFactor) {
            return builder()
                    .taxableDividends(taxableDividends.deflate(inflationFactor))
                    .eligibleDividends(eligibleDividends.deflate(inflationFactor))
                    .partIV(partIV.deflate(inflationFactor))
                    .build();
        }
    }

    /**
     * A connected payer's row of Schedule 3's Part 1: the taxable dividends received from it (column G), the
     * eligible ones among them (H), the Part IV tax on them (L, s. 186(1)(b)) and of it what goes to the eligible
     * RDTOH (M, s. 129(4) "eligible refundable dividend tax on hand" (a)(ii)); the rest goes to the non-eligible
     * RDTOH.
     */
    @Builder(toBuilder = true)
    public record Connected(
            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "240",
                    name = "Taxable dividends deductible from taxable income under section 112",
                    precision = Precision.DOLLARS)
            Money taxableDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "242",
                    name = "Eligible dividends included under column 240",
                    precision = Precision.DOLLARS)
            Money eligibleDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "275",
                    name = "Part IV tax before deductions",
                    precision = Precision.DOLLARS)
            Money partIV,

            @FormLine(
                    form = Form.T2_SCHEDULE_3,
                    line = "280",
                    name = "Part IV tax before deductions on taxable dividends received from connected corporations",
                    precision = Precision.DOLLARS)
            Money partIVToEligibleRdtoh)
            implements Deflatable<Connected> {

        public Connected {
            requireNonNull(taxableDividends);
            requireNonNull(eligibleDividends);
            requireNonNull(partIV);
            requireNonNull(partIVToEligibleRdtoh);
        }

        /** What of its Part IV goes to the non-eligible RDTOH (s. 129(4) "non-eligible refundable dividend tax on hand"). */
        public Money partIVToNonEligibleRdtoh() {
            return partIV.minus(partIVToEligibleRdtoh);
        }

        Connected plus(Connected other) {
            return builder()
                    .taxableDividends(taxableDividends.plus(other.taxableDividends))
                    .eligibleDividends(eligibleDividends.plus(other.eligibleDividends))
                    .partIV(partIV.plus(other.partIV))
                    .partIVToEligibleRdtoh(partIVToEligibleRdtoh.plus(other.partIVToEligibleRdtoh))
                    .build();
        }

        @Override
        public Connected deflate(Factor inflationFactor) {
            return builder()
                    .taxableDividends(taxableDividends.deflate(inflationFactor))
                    .eligibleDividends(eligibleDividends.deflate(inflationFactor))
                    .partIV(partIV.deflate(inflationFactor))
                    .partIVToEligibleRdtoh(partIVToEligibleRdtoh.deflate(inflationFactor))
                    .build();
        }
    }
}
