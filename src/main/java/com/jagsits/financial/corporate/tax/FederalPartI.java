package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;
import lombok.With;

/**
 * Federal Part I by the return's lines (T2 Schedule 200: basic tax on taxable income, less the abatement, the small
 * business deduction and the general rate reduction, plus a CCPC's additional refundable tax), less its foreign tax
 * credit. The response's record of them; {@link T2PartI} is the calculation that works them out.
 *
 * @param smallBusinessIncome         active business income eligible for its small business deduction (or rate):
 *                                    up to the limit
 * @param basicTax                    tax at the basic rate on taxable income
 * @param abatement                   the federal abatement on taxable income earned in a province
 * @param generalTaxReduction         federal: on full rate taxable income (business income not eligible for
 *                                    the small business deduction)
 * @param refundableInvestmentTax     federal, a CCPC's: on aggregate investment income, up to taxable income
 *                                    above small business income (refundable through the RDTOH)
 * @param nonBusinessForeignTaxCredit already taken off the total
 */
@With
@Builder(toBuilder = true)
public record FederalPartI(
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "125(1)(a) to (c)",
                name = "Income eligible for the small business deduction")
        Money smallBusinessIncome,

        @FormLine(form = Form.T2, line = "550", name = "Base amount of Part I tax", precision = Precision.DOLLARS)
        Money basicTax,

        @FormLine(
                form = Form.T2,
                line = "432",
                name = "Personal services business income",
                precision = Precision.DOLLARS)
        Money personalServicesBusinessIncome,

        @FormLine(
                form = Form.T2,
                line = "555",
                name = "Taxable income from a personal services business",
                precision = Precision.DOLLARS)
        Money personalServicesTaxableIncome,

        @FormLine(
                form = Form.T2,
                line = "560",
                name = "Tax on taxable income from a personal services business",
                precision = Precision.DOLLARS)
        Money personalServicesTax,

        @FormLine(form = Form.T2, line = "608", name = "Federal tax abatement", precision = Precision.DOLLARS)
        Money abatement,

        @FormLine(form = Form.T2, line = "430", name = "Small business deduction", precision = Precision.DOLLARS)
        Money smallBusinessDeduction,

        @FormLine(form = Form.T2, line = "638", name = "General tax reduction for CCPCs", precision = Precision.DOLLARS)
        Money generalTaxReduction,

        @FormLine(
                form = Form.T2,
                line = "604",
                name = "Refundable tax on CCPC's or substantive CCPC's investment income",
                precision = Precision.DOLLARS)
        Money refundableInvestmentTax,

        @FormLine(
                form = Form.T2,
                line = "632",
                name = "Federal foreign non-business income tax credit",
                precision = Precision.DOLLARS)
        Money nonBusinessForeignTaxCredit)
        implements Deflatable<FederalPartI> {

    public FederalPartI {
        requireNonNull(smallBusinessIncome);
        requireNonNull(basicTax);
        requireNonNull(personalServicesBusinessIncome);
        requireNonNull(personalServicesTaxableIncome);
        requireNonNull(personalServicesTax);
        requireNonNull(abatement);
        requireNonNull(smallBusinessDeduction);
        requireNonNull(generalTaxReduction);
        requireNonNull(refundableInvestmentTax);
        requireNonNull(nonBusinessForeignTaxCredit);
    }

    @JsonProperty
    @FormLine(form = Form.T2, line = "700", name = "Part I tax payable", precision = Precision.DOLLARS)
    public Money total() {
        return basicTax.plus(personalServicesTax)
                .minus(abatement)
                .minus(smallBusinessDeduction)
                .minus(generalTaxReduction)
                .plus(refundableInvestmentTax)
                .minus(nonBusinessForeignTaxCredit)
                .atLeastZero();
    }

    @Override
    public FederalPartI deflate(Factor inflationFactor) {
        return toBuilder()
                .smallBusinessIncome(smallBusinessIncome.deflate(inflationFactor))
                .basicTax(basicTax.deflate(inflationFactor))
                .personalServicesBusinessIncome(personalServicesBusinessIncome.deflate(inflationFactor))
                .personalServicesTaxableIncome(personalServicesTaxableIncome.deflate(inflationFactor))
                .personalServicesTax(personalServicesTax.deflate(inflationFactor))
                .abatement(abatement.deflate(inflationFactor))
                .smallBusinessDeduction(smallBusinessDeduction.deflate(inflationFactor))
                .generalTaxReduction(generalTaxReduction.deflate(inflationFactor))
                .refundableInvestmentTax(refundableInvestmentTax.deflate(inflationFactor))
                .nonBusinessForeignTaxCredit(nonBusinessForeignTaxCredit.deflate(inflationFactor))
                .build();
    }
}
