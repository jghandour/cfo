package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/**
 * The T2's pages 5 and 8: Part I tax (ITA ss. 123(1), 123.3, 123.4, 123.5, 124(1), 125(1), 126(1)). Line 604, s.
 * 123.3's refundable tax, is on page 8 and so here; the refundable portion (page 6) and what follows are group (3)'s.
 */
public final class PartITax {

    private PartITax() {}

    @Form("T2")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("432") BigDecimal personalServicesBusinessIncome,
            @Line("550") BigDecimal baseAmount,
            @Line("555") BigDecimal personalServicesTaxableIncome,
            @Line("560") BigDecimal personalServicesTax,
            @Line("604") BigDecimal refundableTax,
            @Line("608") BigDecimal abatement,
            @Line("638") BigDecimal generalTaxReduction,
            @Line("700") BigDecimal partITax) {

        public Lines {
            requireNonNull(personalServicesBusinessIncome);
            requireNonNull(baseAmount);
            requireNonNull(personalServicesTaxableIncome);
            requireNonNull(personalServicesTax);
            requireNonNull(refundableTax);
            requireNonNull(abatement);
            requireNonNull(generalTaxReduction);
            requireNonNull(partITax);
        }
    }

    /** Line 604: s. 123.3. */
    public static BigDecimal refundableTax(
            TaxableIncome.Lines taxableIncome, Schedule7.Lines schedule7, SmallBusinessDeduction.Lines deduction) {
        return Amounts.line(CorporateTaxLaw.REFUNDABLE_RATE.of(schedule7
                .aggregateInvestmentIncome()
                .min(Amounts.excess(taxableIncome.taxableIncome(), deduction.least()))));
    }

    /**
     * Part I's lines. Line 700 is the T2's amount K less M, nil at least: each of M's deductions is "from the tax ...
     * otherwise payable" (ss. 123.4(2), 124(1), 125(1), 126(1)), none refunded, so together they take the tax to nil and
     * no further (a reading: a claim of s. 126(1)'s most can pass what the general reduction leaves).
     *
     * @param foreignTaxCredit line 632 as claimed ({@link Schedule21#of})
     */
    public static Lines of(
            CorporateTaxCase c,
            Schedule1.Lines schedule1,
            TaxableIncome.Lines taxableIncome,
            Schedule7.Lines schedule7,
            SmallBusinessDeduction.Lines deduction,
            Schedule21.Lines foreignTaxCredit) {
        BigDecimal baseAmount = baseAmount(taxableIncome);
        BigDecimal personalServicesTax = personalServicesTax(schedule1, taxableIncome);
        BigDecimal refundableTax = refundableTax(taxableIncome, schedule7, deduction);
        BigDecimal abatement = abatement(taxableIncome);
        BigDecimal generalTaxReduction = generalTaxReduction(c, schedule1, taxableIncome, schedule7, deduction);
        return Lines.builder()
                .personalServicesBusinessIncome(Amounts.line(personalServicesBusinessIncome(schedule1)))
                .baseAmount(baseAmount)
                .personalServicesTaxableIncome(Amounts.line(personalServicesTaxableIncome(schedule1, taxableIncome)))
                .personalServicesTax(personalServicesTax)
                .refundableTax(refundableTax)
                .abatement(abatement)
                .generalTaxReduction(generalTaxReduction)
                .partITax(Amounts.excess(
                        Amounts.sum(baseAmount, personalServicesTax, refundableTax),
                        Amounts.sum(
                                deduction.smallBusinessDeduction(),
                                abatement,
                                foreignTaxCredit.foreignNonBusinessIncomeTaxCredit(),
                                generalTaxReduction)))
                .build();
    }

    /** Line 550. */
    public static BigDecimal baseAmount(TaxableIncome.Lines taxableIncome) {
        return Amounts.line(Amounts.times(taxableIncome.taxableIncome(), CorporateTaxLaw.BASIC_RATE));
    }

    /** Line 560: s. 123.5. */
    public static BigDecimal personalServicesTax(Schedule1.Lines schedule1, TaxableIncome.Lines taxableIncome) {
        return Amounts.line(Amounts.times(
                Amounts.line(personalServicesTaxableIncome(schedule1, taxableIncome)),
                CorporateTaxLaw.PERSONAL_SERVICES_RATE));
    }

    /** Line 608: s. 124(1), all the taxable income earned in the province (Income Tax Regulations s. 402). */
    public static BigDecimal abatement(TaxableIncome.Lines taxableIncome) {
        return Amounts.line(Amounts.times(taxableIncome.taxableIncome(), CorporateTaxLaw.ABATEMENT_RATE));
    }

    /** Line 432: s. 123.4(1) "full rate taxable income" (a)(iii). */
    private static BigDecimal personalServicesBusinessIncome(Schedule1.Lines schedule1) {
        var sources = schedule1.sources();
        return sources.personalServicesBusiness() ? Amounts.nil(sources.businessIncome()) : BigDecimal.ZERO;
    }

    /**
     * Line 555, s. 123.5's "taxable income for the year from a personal services business". The Act doesn't divide
     * taxable income by source; the model's reading takes the business's income to the extent of the taxable income,
     * the Division C deductions coming off the other sources first: line 432 as written, no more than line 360.
     */
    private static BigDecimal personalServicesTaxableIncome(
            Schedule1.Lines schedule1, TaxableIncome.Lines taxableIncome) {
        return Amounts.line(personalServicesBusinessIncome(schedule1)).min(taxableIncome.taxableIncome());
    }

    /** Line 638: s. 123.4(2), the full rate taxable income by (b). */
    private static BigDecimal generalTaxReduction(
            CorporateTaxCase c,
            Schedule1.Lines schedule1,
            TaxableIncome.Lines taxableIncome,
            Schedule7.Lines schedule7,
            SmallBusinessDeduction.Lines deduction) {
        BigDecimal fullRateTaxableIncome = Amounts.excess(
                taxableIncome.taxableIncome(),
                Amounts.sum(
                        Amounts.line(personalServicesBusinessIncome(schedule1)),
                        deduction.least(),
                        schedule7.aggregateInvestmentIncome()));
        return Amounts.line(Amounts.times(
                fullRateTaxableIncome, CorporateTaxLaw.generalRateReduction(c.taxYearStart(), c.taxYearEnd())));
    }
}
