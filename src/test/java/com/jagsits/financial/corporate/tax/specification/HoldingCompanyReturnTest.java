package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.GripModel;
import com.jagsits.financial.common.specification.corporate.InvestmentIncomeModel;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Groups (3) to (5) through the whole return, worked by hand before the model ran: an Ontario holding company in 2026
 * with $100,000 of interest, paying $10,000 of eligible and $60,000 of non-eligible dividends.
 */
class HoldingCompanyReturnTest implements WithAssertions {

    /** With a $20,000 portfolio eligible dividend received. */
    @Test
    void theRefundAndTheAccounts() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .interest(new BigDecimal("100000"))
                        .build())
                .dividendsReceived(List.of(CorporateTaxCase.DividendReceived.builder()
                        .amount(new BigDecimal("20000"))
                        .type(CorporateTaxCase.DividendType.ELIGIBLE)
                        .build()))
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .taxableDividendsPaid(new BigDecimal("70000"))
                        .eligibleDividendsPaid(new BigDecimal("10000"))
                        .build())
                .build();

        var lines = CorporateTaxModel.lines(CorporateTaxModel.file(c));

        // The least of 30 2/3% × $100,000 (AII and taxable income alike), $30,666.67, and Part I tax, written $30,667.
        assertThat(lines).containsEntry("T2.450", "30667.00");
        // 38 1/3% × $20,000 = $7,666.67, written $7,667, all to ERDTOH.
        assertThat(lines).containsEntry("SCHEDULE_3.360", "7667.00");
        assertThat(lines).containsEntry("SCHEDULE_3.2J", "7667.00");
        assertThat(lines).containsEntry("T2.530", "7667.00");
        assertThat(lines).containsEntry("T2.545", "30667.00");
        // No income at the general rate: the pool is the dividend received, enough for the $10,000.
        assertThat(lines).containsEntry("SCHEDULE_53.590", "20000.00");
        assertThat(lines).containsEntry("SCHEDULE_55.190", "0.00");
        // 38 1/3% × $10,000 = $3,833.33, written $3,833, from ERDTOH; 38 1/3% × $60,000 = $23,000 from NERDTOH, which
        // has it; 784 $26,833.
        assertThat(lines).containsEntry("T2.CC", "3833.00");
        assertThat(lines).containsEntry("T2.FF", "23000.00");
        assertThat(lines).containsEntry("T2.II", "0.00");
        assertThat(lines).containsEntry("T2.784", "26833.00");
        // 11.5% of $100,000 and no small business income.
        assertThat(lines).containsEntry("SCHEDULE_500.1C", "11500.00");
        assertThat(lines).containsEntry("SCHEDULE_500.2O", "0.00");
    }

    /**
     * $100,000 of interest and no pool (adjusted taxable income nil): of $70,000 of taxable dividends paid, $10,000
     * designated eligible is all an excessive designation, and $4,000 of it is elected under s. 185.1(2). By (a) the
     * eligible dividend is $6,000 and by (b) the $4,000 a separate non-eligible dividend, so line 460 stays $70,000 and
     * line 465 is $6,000. Part III.1: 20% of the $6,000 not elected. ERDTOH is nil, so CC is; FF is 38 1/3% of line
     * 470's $64,000, $24,533.33, written $24,533, from NERDTOH's $30,667 (line 545, 30 2/3% × $100,000 written); II is nil, as FF refunds all line 470's (s. 129(1)(a)(ii)(B):
     * ERDTOH can refund a non-eligible dividend, never NERDTOH an eligible one; first worked the other way, corrected
     * from the provision once the model ran).
     */
    @Test
    void anExcessiveDesignationElectedOrdinary() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .interest(new BigDecimal("100000"))
                        .build())
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .taxableDividendsPaid(new BigDecimal("70000"))
                        .eligibleDividendsPaid(new BigDecimal("10000"))
                        .build())
                .generalRateIncomePool(GripModel.Facts.builder()
                        .electedOrdinary(new BigDecimal("4000"))
                        .build())
                .build();

        var lines = CorporateTaxModel.lines(CorporateTaxModel.file(c));

        assertThat(lines).containsEntry("SCHEDULE_53.590", "0.00");
        assertThat(lines).containsEntry("SCHEDULE_55.A", "10000.00");
        assertThat(lines).containsEntry("SCHEDULE_55.180", "4000.00");
        assertThat(lines).containsEntry("SCHEDULE_55.190", "1200.00");
        assertThat(lines).containsEntry("SCHEDULE_3.460", "70000.00");
        assertThat(lines).containsEntry("SCHEDULE_3.465", "6000.00");
        assertThat(lines).containsEntry("T2.CC", "0.00");
        assertThat(lines).containsEntry("T2.FF", "24533.00");
        assertThat(lines).containsEntry("T2.II", "0.00");
        assertThat(lines).containsEntry("T2.784", "24533.00");
    }
}
