package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * Ontario's corporate income tax amounts, Schedules 500 and 5. Part 2's 2A, 2B, 2D, 2F and 2K repeat lines written
 * elsewhere (T2 lines 400, 405, 415 and 515, and 1A) and aren't written again.
 *
 * @param businessLimit 2C: the limit allocated it by the year's days, which Schedule 500 takes from line 410
 * @param taxableCapitalReduction 2E: Taxation Act, 2007 s. 31(5.5.1)'s reduction, 2C × line 415 ÷ $90,000
 * @param businessLimitSubtotal 2G: 2C less 2E and what it assigns (s. 31(5.6)), nil at least
 * @param domesticFactor 2I: its taxable income for Ontario over its taxable income for every province, one for a
 *     corporation whose income is all Ontario's
 * @param deductionBeforeJuly2026 2M: the deduction's parts for the days before July 1, 2026, written once in whole
 *     dollars from the parts
 * @param deductionAfterJune2026 2N: the parts for the days after June 30, 2026, written once the same way
 * @param deductionSplit the day Schedule 500 (26) splits the deduction at, 2M before it and 2N from it
 */
@JsonTypeName("ON")
@Builder(toBuilder = true)
public record OntarioCorporateTaxAmounts(
        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "1A",
                name = "Ontario taxable income",
                precision = Precision.DOLLARS)
        Money taxableIncome,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2C",
                name = "Line 410 of the T2 return",
                precision = Precision.DOLLARS)
        Money businessLimit,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2E",
                name = "Amount 2C × Amount 2D",
                precision = Precision.DOLLARS)
        Money taxableCapitalReduction,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2G",
                name = "Subtotal (amount 2C minus amount 2E minus amount 2F)",
                precision = Precision.DOLLARS)
        Money businessLimitSubtotal,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2H",
                name = "Amount 2A, 2B or 2G whichever is the least",
                precision = Precision.DOLLARS)
        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2L",
                name = "Ontario small business income",
                precision = Precision.DOLLARS)
        Money smallBusinessIncome,

        @FormLine(form = Form.T2_SCHEDULE_500, line = "2I", name = "Ontario domestic factor (ODF)")
        Rate domesticFactor,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "1C",
                name = "Ontario basic income tax",
                precision = Precision.DOLLARS)
        @FormLine(
                form = Form.T2_SCHEDULE_5,
                line = "270",
                name = "Ontario basic income tax",
                precision = Precision.DOLLARS)
        Money basicTax,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2O",
                name = "Ontario small business deduction",
                precision = Precision.DOLLARS)
        @FormLine(
                form = Form.T2_SCHEDULE_5,
                line = "402",
                name = "Ontario small business deduction",
                precision = Precision.DOLLARS)
        Money smallBusinessDeduction,

        @JsonIgnore List<DeductionPart> smallBusinessDeductionByRate,

        @FormLine(
                form = Form.T2_SCHEDULE_5,
                line = "408",
                name = "Ontario foreign tax credit",
                precision = Precision.DOLLARS)
        Money nonBusinessForeignTaxCredit,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2M",
                name = "Ontario small business deduction before July 1, 2026",
                precision = Precision.DOLLARS)
        Money deductionBeforeJuly2026,

        @FormLine(
                form = Form.T2_SCHEDULE_500,
                line = "2N",
                name = "Ontario small business deduction after June 30, 2026",
                precision = Precision.DOLLARS)
        Money deductionAfterJune2026,

        @JsonIgnore LocalDate deductionSplit)
        implements ProvincialPartI {

    public OntarioCorporateTaxAmounts {
        requireNonNull(taxableIncome);
        requireNonNull(businessLimit);
        requireNonNull(taxableCapitalReduction);
        requireNonNull(businessLimitSubtotal);
        requireNonNull(domesticFactor);
        requireNonNull(smallBusinessIncome);
        requireNonNull(basicTax);
        requireNonNull(smallBusinessDeduction);
        smallBusinessDeductionByRate = List.copyOf(smallBusinessDeductionByRate);
        requireNonNull(nonBusinessForeignTaxCredit);
        requireNonNull(deductionBeforeJuly2026);
        requireNonNull(deductionAfterJune2026);
        requireNonNull(deductionSplit);
    }

    @Override
    @JsonProperty
    @FormLine(form = Form.T2_SCHEDULE_5, line = "290", name = "Net Ontario tax payable", precision = Precision.DOLLARS)
    public Money total() {
        return basicTax.minus(smallBusinessDeduction)
                .minus(nonBusinessForeignTaxCredit)
                .atLeastZero();
    }

    @Override
    public OntarioCorporateTaxAmounts deflate(Factor inflationFactor) {
        return toBuilder()
                .taxableIncome(taxableIncome.deflate(inflationFactor))
                .businessLimit(businessLimit.deflate(inflationFactor))
                .taxableCapitalReduction(taxableCapitalReduction.deflate(inflationFactor))
                .businessLimitSubtotal(businessLimitSubtotal.deflate(inflationFactor))
                .smallBusinessIncome(smallBusinessIncome.deflate(inflationFactor))
                .basicTax(basicTax.deflate(inflationFactor))
                .smallBusinessDeduction(smallBusinessDeduction.deflate(inflationFactor))
                .smallBusinessDeductionByRate(smallBusinessDeductionByRate.stream()
                        .map(part -> part.toBuilder()
                                .amount(part.amount().deflate(inflationFactor))
                                .build())
                        .toList())
                .nonBusinessForeignTaxCredit(nonBusinessForeignTaxCredit.deflate(inflationFactor))
                .deductionBeforeJuly2026(deductionBeforeJuly2026.deflate(inflationFactor))
                .deductionAfterJune2026(deductionAfterJune2026.deflate(inflationFactor))
                .build();
    }

    /**
     * The deduction's part for the days of the year a rate applies (Taxation Act, 2007 s. 31(4), each paragraph's
     * "number of days in the taxation year" over the year's), exact: Schedule 500's 2M and 2N write the parts on each
     * side of July 1, 2026 in whole dollars, and the deduction (2O) is their sum.
     *
     * @param from the first day of the year the rate applies
     * @param rate the general rate less the small business rate
     */
    @Builder(toBuilder = true)
    public record DeductionPart(
            LocalDate from,
            int days,

            @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(4)", name = "Small business deduction rate")
            Rate rate,

            @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(4)", name = "Small business deduction rate")
            Money amount) {

        public DeductionPart {
            requireNonNull(from);
            requireNonNull(rate);
            requireNonNull(amount);
        }
    }
}
