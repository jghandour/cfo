package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.InvestmentIncomeModel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Cases worked by hand from s. 123.3, 129 and 186, and the T2's pages 6 and 7 and Schedule 3, before any engine ran. */
class InvestmentIncomeModelTest implements WithAssertions {

    /**
     * A holding company with $60,000 of investment income, $10,000 of portfolio eligible dividends and $30,000 of
     * non-eligible dividends from a connected payer that paid $60,000 in all and got $18,000 back ($15,000 from its
     * NERDTOH, $3,000 more from its ERDTOH).
     */
    private static InvestmentIncomeModel.Case holding() {
        var payer = InvestmentIncomeModel.ConnectedPayer.builder()
                .taxableDividendsPaid(amount("60000"))
                .eligibleDividendsPaid(BigDecimal.ZERO)
                .eligibleDividendRefund(BigDecimal.ZERO)
                .nonEligibleDividendRefund(amount("15000"))
                .additionalNonEligibleDividendRefund(amount("3000"))
                .build();
        return InvestmentIncomeModel.Case.builder()
                .taxableIncome(amount("150000"))
                .smallBusinessIncome(amount("100000"))
                .aggregateInvestmentIncome(amount("60000"))
                .partITax(amount("55333.33"))
                .received(List.of(
                        InvestmentIncomeModel.Received.builder()
                                .taxable(amount("10000"))
                                .eligible(amount("10000"))
                                .build(),
                        InvestmentIncomeModel.Received.builder()
                                .taxable(amount("30000"))
                                .eligible(BigDecimal.ZERO)
                                .payer(payer)
                                .build()))
                .taxableDividendsPaid(amount("99000"))
                .eligibleDividendsPaid(amount("9000"))
                .erdtohPrior(amount("2000"))
                .eligibleRefundPrior(amount("500"))
                .nerdtohPrior(amount("10000"))
                .nonEligibleRefundPrior(amount("4000"))
                .build();
    }

    /**
     * s. 186(1)(a)'s 38 1/3% is 23/60 exactly (A6.2): a portfolio dividend of $3,000,690 bears $1,150,264.50, a half
     * dollar that the row's column K writes up, $1,150,265; a 34-digit rate would leave it a hair under the half.
     */
    @Test
    void theActsFractionIsExact() {
        var lines = InvestmentIncomeModel.schedule3(holding().toBuilder()
                .received(List.of(InvestmentIncomeModel.Received.builder()
                        .taxable(amount("3000690"))
                        .eligible(BigDecimal.ZERO)
                        .build()))
                .build());

        assertThat(InvestmentIncomeModel.PART_IV_RATE.of(amount("3000690"))).isEqualByComparingTo("1150264.5");
        assertThat(cents(lines.partIVByRow())).isEqualByComparingTo("1150265");
    }

    /**
     * Schedule 3's connected row as one product each (A5): G $2,002, H $1,001, the payer's I $4,000 (465 and 470
     * $2,000 each), CC $490, FF $1,000, II $490, J $1,980. Column L is $1,980 × $2,002 ÷ $4,000 = $990.99, written
     * $991; note 5's (i) $490 × $1,001 ÷ $2,000 and (ii) $490 × $1,001 ÷ $2,000 are each $245.245, their sum $490.49,
     * so column M is $490 (each written at the cent first, $490.50, it would be $491).
     */
    @Test
    void aConnectedRowIsOneProductEach() {
        var lines = InvestmentIncomeModel.schedule3(holding().toBuilder()
                .received(List.of(InvestmentIncomeModel.Received.builder()
                        .taxable(amount("2002"))
                        .eligible(amount("1001"))
                        .payer(InvestmentIncomeModel.ConnectedPayer.builder()
                                .taxableDividendsPaid(amount("4000"))
                                .eligibleDividendsPaid(amount("2000"))
                                .eligibleDividendRefund(amount("490"))
                                .nonEligibleDividendRefund(amount("1000"))
                                .additionalNonEligibleDividendRefund(amount("490"))
                                .build())
                        .build()))
                .build());

        assertThat(cents(lines.partIVByRow())).isEqualByComparingTo("991");
        assertThat(cents(lines.connectedPartIVByRow())).isEqualByComparingTo("490");
    }

    @Test
    void theYearsRefundableTaxAndAccounts() {
        var lines = InvestmentIncomeModel.of(holding());

        // s. 123.3: 10 2/3% of the lesser of $60,000 and $150,000 − $100,000.
        assertThat(cents(InvestmentIncomeModel.refundableTax(amount("150000"), amount("100000"), amount("60000"))))
                .isEqualByComparingTo("5333.33");
        // Line 450, the least of 30 2/3% × $60,000, 30 2/3% × $50,000 ($15,333.33) and Part I tax with that
        // $5,333.33, written $15,333.
        assertThat(cents(lines.refundablePortion())).isEqualByComparingTo("15333");
        // Schedule 3, each row written: 38 1/3% × $10,000 = $3,833.33, written $3,833; $18,000 / $60,000 × $30,000 =
        // $9,000; line 2D $12,833.
        assertThat(cents(lines.schedule3().beforeDeductions())).isEqualByComparingTo("12833");
        assertThat(cents(lines.schedule3().payable())).isEqualByComparingTo("12833");
        // Note 5: $3,000 / $60,000 × $30,000 of the connected dividend came from the payer's ERDTOH.
        assertThat(cents(lines.schedule3().connectedForErdtoh())).isEqualByComparingTo("1500");
        // Line 530: $2,000 + ($1,500 + $3,833) − $500.
        assertThat(cents(lines.erdtoh())).isEqualByComparingTo("6833");
        // Line 545: $10,000 + $15,333 + ($12,833 − $5,333) − $4,000.
        assertThat(cents(lines.nerdtoh())).isEqualByComparingTo("28833");
        // CC 38 1/3% × $9,000 = $3,450; DD 38 1/3% × $90,000 = $34,500 capped at line 545's $28,833; II the rest of
        // $34,500 from what ERDTOH has left, $6,833 − $3,450 = $3,383; 784 their sum.
        assertThat(cents(lines.eligibleDividendRefund())).isEqualByComparingTo("3450");
        assertThat(cents(lines.nonEligibleDividendRefund())).isEqualByComparingTo("28833");
        assertThat(cents(lines.additionalNonEligibleDividendRefund())).isEqualByComparingTo("3383");
        assertThat(cents(lines.dividendRefund())).isEqualByComparingTo("35666");
    }

    /**
     * s. 129(4.2): $30,000 of losses take 38 1/3% × $30,000 = $11,500, the non-eligible part's $7,500 first, so
     * $12,833 − $11,500 = $1,333 of Part IV is payable, all of it on the eligible part ($5,333 − $4,000).
     */
    @Test
    void lossesTakeTheNonEligiblePartFirst() {
        var lines = InvestmentIncomeModel.of(
                holding().toBuilder().lossesClaimed(amount("30000")).build());

        assertThat(cents(lines.schedule3().payable())).isEqualByComparingTo("1333");
        assertThat(cents(InvestmentIncomeModel.partIVForErdtoh(lines.schedule3())))
                .isEqualByComparingTo("1333");
        // $2,000 + $1,333 − $500, and NERDTOH gets no Part IV: $10,000 + $15,333 − $4,000.
        assertThat(cents(lines.erdtoh())).isEqualByComparingTo("2833");
        assertThat(cents(lines.nerdtoh())).isEqualByComparingTo("21333");
    }

    /** Line 450's (a)(i): foreign non-business tax over 8% of foreign investment income comes off 30 2/3% of AII. */
    @Test
    void foreignTaxReducesTheRefundablePortion() {
        var lines = InvestmentIncomeModel.of(InvestmentIncomeModel.Case.builder()
                .taxableIncome(amount("100000"))
                .aggregateInvestmentIncome(amount("100000"))
                .foreignInvestmentIncome(amount("20000"))
                .foreignNonBusinessIncomeTaxCredit(amount("3000"))
                .partITax(amount("40000"))
                .build());

        // (i) $30,666.67 − ($3,000 − $1,600); (ii) 30 2/3% × ($100,000 − 75/29 × $3,000) = $28,287.36, the least,
        // written $28,287.
        assertThat(cents(lines.refundablePortion())).isEqualByComparingTo("28287");
    }

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    private static BigDecimal cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
