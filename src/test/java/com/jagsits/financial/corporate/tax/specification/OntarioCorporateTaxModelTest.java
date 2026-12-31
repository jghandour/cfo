package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.OntarioCorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.ProvincialCorporateTaxModel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Cases worked by hand from the Taxation Act, 2007 ss. 29 and 31 and Schedule 500, before any engine ran. */
class OntarioCorporateTaxModelTest implements WithAssertions {

    private static final OntarioCorporateTaxModel ONTARIO = new OntarioCorporateTaxModel();

    private static ProvincialCorporateTaxModel.Case calendar2026() {
        return ProvincialCorporateTaxModel.Case.builder()
                .yearStart(LocalDate.parse("2026-01-01"))
                .yearEnd(LocalDate.parse("2026-12-31"))
                .taxableIncome(amount("300000"))
                .provincialTaxableIncome(amount("300000"))
                .taxableIncomeInProvinces(amount("300000"))
                .activeBusinessIncome(amount("250000"))
                .taxableIncomeForSmallBusiness(amount("300000"))
                .taxableCapital(amount("5000000"))
                .build();
    }

    /**
     * 11.5% of $300,000; the deduction on $250,000 at 8.3% for 181 of 365 days and 9.3% for 184 (Schedule 500 (26),
     * lines 2M and 2N), each written in dollars: $20,750 × 181/365 = $10,289.73, written $10,290; $23,250 × 184/365 =
     * $11,720.55, written $11,721; line 2O $10,290 + $11,721 = $22,011, the tax $34,500 − $22,011 = $12,489.
     */
    @Test
    void theDeductionIsSplitAtJulyFirst2026() {
        var lines = ONTARIO.of(calendar2026());

        assertThat(cents(lines.basicTax())).isEqualByComparingTo("34500.00");
        assertThat(cents(lines.ontarioSmallBusinessIncome())).isEqualByComparingTo("250000.00");
        assertThat(cents(lines.deductionBeforeJuly2026())).isEqualByComparingTo("10290");
        assertThat(cents(lines.deductionAfterJune2026())).isEqualByComparingTo("11721");
        assertThat(cents(lines.smallBusinessDeduction())).isEqualByComparingTo("22011");
        assertThat(cents(lines.tax())).isEqualByComparingTo("12489");
    }

    @Test
    void aYearBeforeJuly2026HasOneRate() {
        var lines = ONTARIO.of(calendar2026().toBuilder()
                .yearStart(LocalDate.parse("2025-01-01"))
                .yearEnd(LocalDate.parse("2025-12-31"))
                .build());

        assertThat(cents(lines.deductionBeforeJuly2026())).isEqualByComparingTo("20750.00");
        assertThat(lines.deductionAfterJune2026()).isEqualByComparingTo("0");
    }

    /** s. 31(5.5.1): $20 million of taxable capital takes $500,000 × 0.225% × $10 million / $90,000. */
    @Test
    void taxableCapitalReducesTheLimit() {
        var lines = ONTARIO.of(calendar2026().toBuilder()
                .taxableCapitalLastYear(amount("20000000"))
                .activeBusinessIncome(amount("450000"))
                .build());

        assertThat(cents(lines.ontarioBusinessLimit())).isEqualByComparingTo("375000.00");
        assertThat(cents(lines.ontarioSmallBusinessIncome())).isEqualByComparingTo("300000.00");
    }

    /** s. 31(5.1): 40% assigned in the agreement; associated without one, nil. */
    @Test
    void anAssociatedCorporationTakesItsShare() {
        var shared = calendar2026().toBuilder().associated(true).build();

        assertThat(OntarioCorporateTaxModel.ontarioBusinessLimit(
                        shared.toBuilder().agreementShare(new BigDecimal("0.4")).build()))
                .isEqualByComparingTo("200000");
        assertThat(OntarioCorporateTaxModel.ontarioBusinessLimit(shared)).isEqualByComparingTo("0");
    }

    /**
     * s. 31(4) counts "the number of days in the taxation year": a year from March 8, 2026, 299 days, has 115 before
     * July 1 and 184 after, so the deduction on $100,000 is 8.3% × 115/299 and 9.3% × 184/299 ($3,192.31 and $5,723.08,
     * written $3,192 and $5,723; line 2O $8,915), not the calendar year's 181/365 and 184/365.
     */
    @Test
    void aShortYearWeighsTheRatesByItsOwnDays() {
        var lines = ONTARIO.of(calendar2026().toBuilder()
                .yearStart(LocalDate.parse("2026-03-08"))
                .activeBusinessIncome(amount("100000"))
                .build());

        assertThat(cents(lines.deductionBeforeJuly2026())).isEqualByComparingTo("3192");
        assertThat(cents(lines.deductionAfterJune2026())).isEqualByComparingTo("5723");
        assertThat(cents(lines.smallBusinessDeduction())).isEqualByComparingTo("8915");
    }

    /** s. 31(5.4)(b): 181 days is less than 51 weeks; $500,000 × 181/365, written in dollars as line 410 is (2C). */
    @Test
    void aShortYearProratesTheLimit() {
        var c = calendar2026().toBuilder()
                .yearEnd(LocalDate.parse("2026-06-30"))
                .build();

        assertThat(cents(OntarioCorporateTaxModel.ontarioBusinessLimit(c))).isEqualByComparingTo("247945");
        assertThat(ONTARIO.of(c).deductionAfterJune2026()).isEqualByComparingTo("0");
    }

    /** s. 31(3): the domestic factor takes Ontario's share, and Ontario's taxable income caps the income. */
    @Test
    void anotherProvincesShareIsLeftOut() {
        var lines = ONTARIO.of(calendar2026().toBuilder()
                .provincialTaxableIncome(amount("120000"))
                .build());

        assertThat(cents(lines.ontarioDomesticFactor())).isEqualByComparingTo("0.40");
        assertThat(cents(lines.ontarioSmallBusinessIncome())).isEqualByComparingTo("100000.00");
        assertThat(cents(lines.basicTax())).isEqualByComparingTo("13800.00");
    }

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    private static BigDecimal cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
