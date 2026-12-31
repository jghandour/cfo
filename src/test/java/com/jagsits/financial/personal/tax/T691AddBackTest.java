package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * T691 line 80 single half-up rounding across disallowed deductions and line 1 adjustment for line 25300 claimed
 * past net income under s. 111(8) E(b).
 */
class T691AddBackTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    @Test
    void twoOneCentDeductionsRoundOnceAtLine80() {
        // Net income = $100,000 + $200,000 - $0.02 = $299,999.98; disallowed sum = $0.02 -> line 80 = $0.01 (not $0.02
        // from rounding each $0.01 half up separately). Adjusted taxable income = $500,000.00 - $0.01 = $499,999.99.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .carryingCharges(Money.of("0.01"))
                        .childCare(Money.of("0.01"))
                        .build()));

        assertThat(tax.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of("499999.99"));
    }

    @Test
    void disabilitySupportsAndMovingExpensesRoundOnceAtLine80() {
        // Disallowed sum = $0.01 + $0.01 = $0.02 -> line 80 = $0.01 (not $0.02 from two lines). Adjusted taxable income
        // = $500,000.00 - $0.01 = $499,999.99; a lone $0.01 leaves line 80 = $0.01 and adjusted taxable $500,000.00.
        var both = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .disabilitySupports(Money.of("0.01"))
                        .movingExpenses(Money.of("0.01"))
                        .build()));
        var one = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .movingExpenses(Money.of("0.01"))
                        .build()));

        assertThat(both.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of("499999.99"));
        assertThat(one.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of("500000.00"));
    }

    @Test
    void threeCentDeductionRoundsHalfUpAtLine80() {
        // Disallowed sum = $0.03 -> line 80 = $0.02 (allowed $0.01). Adjusted taxable income = $499,999.99.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .carryingCharges(Money.of("0.03"))
                        .build()));

        assertThat(tax.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of("499999.99"));
    }

    @Test
    void northernResidentsDeductionHalfAddedBackAtLine80() {
        // s. 127.52(1)(h)(iv) allows 1/2 of the s. 110.7(1) deduction: T691 line 62 (line 25500) summed at line 78 with
        // the others. $10,000.01 deducted, within s. 110.7(1)(b)'s share of net income, and $0.01 of carrying
        // charges: line 78 $10,000.02, line 80 $5,000.01, rounded once. Adjusted taxable income = $499,999.99 −
        // $10,000.01 + $5,000.01 = $494,999.99.
        var tax = tax(TaxpayerIncome.builder()
                .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                        .northernResidents(Money.of("10000.01"))
                        .build())
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .carryingCharges(Money.of("0.01"))
                        .build()));

        assertThat(tax.t691().disallowedDeductionsAdded()).isEqualByComparingTo(Money.of("5000.01"));
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of("494999.99"));
    }

    @Test
    void selfEmployedCppDeductionHalfAddedBackAtLine80() {
        // s. 127.52(1)(j)(iii) allows 1/2 of the s. 60(e) deduction: T691 line 57 (line 22200) summed at line 78 with
        // the others. $10,000.01 deducted and $0.01 of carrying charges: line 78 $10,000.02, line 80 $5,000.01, rounded
        // once. Adjusted taxable income = $499,999.99 − $10,000.01 + $5,000.01 = $494,999.99.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .selfEmployedCpp(TaxpayerIncome.SelfEmployedCpp.NONE.toBuilder()
                                .deduction(Money.of("10000.01"))
                                .build())
                        .carryingCharges(Money.of("0.01"))
                        .build()));

        assertThat(tax.t691().disallowedDeductionsAdded()).isEqualByComparingTo(Money.of("5000.01"));
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of("494999.99"));
    }

    @Test
    void netCapitalLossClaimedPastNetIncomeAdjustsUnflooredLine1() {
        // Year before death (s. 111(2)): $350,000 net capital loss claimed against $300,000 net income creates a
        // $50,000 non-capital loss under s. 111(8) E(b). Unfloored line 1 = -$50,000; + $200,000 (half gain) = $150,000
        // (s. 127.52(1)(i)(ii) allows 100% of line 25300; starting from floored taxable income $0 gave $200,000).
        var tax = tax(TaxpayerIncome.builder()
                .status(TaxpayerIncome.Status.NONE.toBuilder()
                        .diesThisYearOrNext(true)
                        .build())
                .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(Year.of(2024), Money.of(400_000))))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .netCapitalLosses(new Claim.Given(Money.of(350_000)))
                        .build()));

        assertThat(tax.taxableIncome()).isEqualByComparingTo(Money.ZERO);
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualByComparingTo(Money.of(150_000));
    }

    private PersonalTax tax(TaxpayerIncome.TaxpayerIncomeBuilder income) {
        return engine.tax(
                YEAR,
                income.province(Province.ON)
                        .age(40)
                        .lines(T1Income.builder()
                                .employmentIncome(Money.of(100_000))
                                .sharesGainOrLoss(Money.of(400_000))
                                .build())
                        .build(),
                InflationIndex.of(YEAR, Rate.ZERO));
    }
}
