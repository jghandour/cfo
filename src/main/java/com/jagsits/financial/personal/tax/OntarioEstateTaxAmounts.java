package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * T3ON, a trust's Ontario tax.
 *
 * @param dividendTaxCredit T3ON Chart 1 line 37
 */
@JsonTypeName("ON")
@Builder(toBuilder = true)
public record OntarioEstateTaxAmounts(
        @FormLine(form = Form.T3ON, line = "13401", name = "Ontario tax on taxable income", precision = Precision.CENTS)
        Money taxOnTaxableIncome,

        @FormLine(
                form = Form.T3ON,
                line = "13414",
                name = "Ontario donation and gift credit",
                precision = Precision.CENTS)
        Money donationCredit,

        @FormLine(form = Form.T3ON, line = "13416", name = "Ontario minimum tax carryover", precision = Precision.CENTS)
        Money minimumTaxCarryover,

        @FormLine(form = Form.T3ON, line = "13410", name = "Ontario surtax", precision = Precision.CENTS)
        Money surtax,

        @FormLine(form = Form.T3ON, line = "37", name = "Ontario dividend tax credit", precision = Precision.CENTS)
        Money dividendTaxCredit,

        @FormLine(form = Form.T3ON, line = "13430", name = "Ontario foreign tax credit", precision = Precision.CENTS)
        Money foreignTaxCredit,

        @FormLine(
                form = Form.T3ON,
                line = "13402",
                name = "Ontario additional tax for minimum tax purposes",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3ON,
                line = "48",
                name = "Ontario additional tax for minimum tax purposes (Chart 2)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "Chart 3 amount E",
                name = "Ontario additional tax for minimum tax purposes",
                precision = Precision.CENTS)
        Money additionalTax,

        @FormLine(form = Form.T3, line = "48", name = "Provincial or territorial tax", precision = Precision.CENTS)
        @FormLine(form = Form.T3ON, line = "13460", name = "Ontario tax", precision = Precision.CENTS)
        Money tax)
        implements PersonalTaxEngine.ProvincialEstateTax {

    public OntarioEstateTaxAmounts {
        requireNonNull(taxOnTaxableIncome);
        requireNonNull(donationCredit);
        requireNonNull(minimumTaxCarryover);
        requireNonNull(surtax);
        requireNonNull(dividendTaxCredit);
        requireNonNull(foreignTaxCredit);
        requireNonNull(additionalTax);
        requireNonNull(tax);
    }

    @Override
    public OntarioEstateTaxAmounts deflate(Factor inflationFactor) {
        return toBuilder()
                .taxOnTaxableIncome(taxOnTaxableIncome.deflate(inflationFactor))
                .donationCredit(donationCredit.deflate(inflationFactor))
                .minimumTaxCarryover(minimumTaxCarryover.deflate(inflationFactor))
                .surtax(surtax.deflate(inflationFactor))
                .dividendTaxCredit(dividendTaxCredit.deflate(inflationFactor))
                .foreignTaxCredit(foreignTaxCredit.deflate(inflationFactor))
                .additionalTax(additionalTax.deflate(inflationFactor))
                .tax(tax.deflate(inflationFactor))
                .build();
    }
}
