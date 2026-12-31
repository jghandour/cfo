package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import java.time.Year;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 127.52(1)(i) and (j), worked by hand from the Act before the engine ran: half of union dues (s. 8(1)(i)), which
 * only payroll's year-end tax deducts, so neither a calculator request nor the reference model reaches them; half of
 * disability supports (s. 64, T691 line 55), moving expenses (s. 62(1), T691 line 56), and the child care deduction
 * (s. 63(1)); and half of a whole line 25200 claim past net income (para. (i)(i)). 2026, $100,000 of salary and a
 * $400,000 gain; the exemption s. 127.51's C, $181,440 for 2026 (s. 117(2)(d)'s first amount), the rate its A, 20.5%.
 */
class T691MinimumTaxDeductionsTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    @Test
    void halfOfUnionDuesIsAddedBack() {
        // Net and taxable income $100,000 + $200,000 − $2,000 = $298,000. Adjusted taxable income: the whole gain,
        // half the dues: $100,000 + $400,000 − $1,000 = $499,000; less $181,440 = $317,560; × 20.5% = $65,099.80.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .unionDues(Money.of(2_000))
                        .build()));

        assertThat(tax.taxableIncome()).isEqualTo(Money.of(298_000));
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(499_000));
        assertThat(tax.t691().netAdjustedTaxableIncome()).isEqualTo(Money.of(317_560));
        assertThat(tax.t691().grossMinimumAmount()).isEqualTo(Money.of("65099.8"));
    }

    @Test
    void halfOfTheChildCareDeductionIsAddedBack() {
        // Net income $292,000 with $8,000 of child care; adjusted taxable income $500,000 − $4,000 = $496,000 (not
        // $492,000: $4,000 × 20.5% = $820 of minimum amount); less $181,440 = $314,560; × 20.5% = $64,484.80.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .childCare(Money.of(8_000))
                        .build()));

        assertThat(tax.taxableIncome()).isEqualTo(Money.of(292_000));
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(496_000));
        assertThat(tax.t691().netAdjustedTaxableIncome()).isEqualTo(Money.of(314_560));
        assertThat(tax.t691().grossMinimumAmount()).isEqualTo(Money.of("64484.8"));
    }

    @Test
    void halfOfDisabilitySupportsDeductionIsAddedBack() {
        // s. 127.52(1)(j)(vi), T691 line 55: net income $290,000 with $10,000 of line 21500; adjusted taxable income
        // $500,000 − $5,000 = $495,000; less $181,440 = $313,560; × 20.5% = $64,279.80.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .disabilitySupports(Money.of(10_000))
                        .build()));

        assertThat(tax.taxableIncome()).isEqualTo(Money.of(290_000));
        assertThat(tax.t691().disallowedDeductions()).isEqualTo(Money.of(10_000));
        assertThat(tax.t691().disallowedDeductionsAdded()).isEqualTo(Money.of(5_000));
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(495_000));
        assertThat(tax.t691().netAdjustedTaxableIncome()).isEqualTo(Money.of(313_560));
        assertThat(tax.t691().grossMinimumAmount()).isEqualTo(Money.of("64279.8"));
    }

    @Test
    void halfOfMovingExpensesIsAddedBack() {
        // s. 127.52(1)(j)(iv), T691 line 56: net income $288,000 with $12,000 of line 21900; adjusted taxable income
        // $500,000 − $6,000 = $494,000; less $181,440 = $312,560; × 20.5% = $64,074.80.
        var tax = tax(TaxpayerIncome.builder()
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .movingExpenses(Money.of(12_000))
                        .build()));

        assertThat(tax.taxableIncome()).isEqualTo(Money.of(288_000));
        assertThat(tax.t691().disallowedDeductions()).isEqualTo(Money.of(12_000));
        assertThat(tax.t691().disallowedDeductionsAdded()).isEqualTo(Money.of(6_000));
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(494_000));
        assertThat(tax.t691().netAdjustedTaxableIncome()).isEqualTo(Money.of(312_560));
        assertThat(tax.t691().grossMinimumAmount()).isEqualTo(Money.of("64074.8"));
    }

    @Test
    void halfOfTheWholeNonCapitalLossClaimIsDeducted() {
        // Para. (i)(i): the lesser of half the amounts deducted under s. 111(1)(a) and half the pool. $350,000 claimed
        // of $400,000 against net income of $300,000: taxable income nil. Adjusted taxable income $500,000 − $175,000 =
        // $325,000 (not $500,000 − $300,000 + $175,000 = $375,000, half of only what taxable income took added back);
        // less $181,440 = $143,560; × 20.5% = $29,429.80.
        var tax = tax(TaxpayerIncome.builder()
                .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                        .nonCapitalLosses(new TreeMap<>(Map.of(YEAR.minusYears(1), Money.of(400_000))))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .nonCapitalLosses(new Claim.Given(Money.of(350_000)))
                        .build()));

        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(325_000));
        assertThat(tax.t691().netAdjustedTaxableIncome()).isEqualTo(Money.of(143_560));
        assertThat(tax.t691().grossMinimumAmount()).isEqualTo(Money.of("29429.8"));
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
