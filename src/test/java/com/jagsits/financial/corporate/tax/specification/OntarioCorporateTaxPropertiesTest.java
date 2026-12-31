package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries.shares;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries;
import com.jagsits.financial.common.specification.corporate.OntarioCorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.ProvincialCorporateTaxModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Group (5)'s properties, on the model; the engine joins them with its adapter. */
class OntarioCorporateTaxPropertiesTest implements WithAssertions {
    /**
     * Taxation Act, 2007 s. 31: the deduction is never more than the basic tax (every s. 31(4) rate is under its day's
     * s. 29(2) rate), and more taxable capital never a higher limit.
     */
    @Property(tries = Tries.NORMAL)
    void ontariosDeductionNeverExceedsItsBasicTax(
            @ForAll("ontarioCases") ProvincialCorporateTaxModel.Case c, @ForAll("amounts") BigDecimal more) {
        var ontario = new OntarioCorporateTaxModel();
        var lines = ontario.of(c);

        assertThat(lines.smallBusinessDeduction()).isLessThanOrEqualTo(lines.basicTax());
        assertThat(OntarioCorporateTaxModel.ontarioBusinessLimit(c.toBuilder()
                        .taxableCapitalLastYear(c.taxableCapitalLastYear().add(more.multiply(BigDecimal.valueOf(100))))
                        .build()))
                .isLessThanOrEqualTo(OntarioCorporateTaxModel.ontarioBusinessLimit(c));
    }

    /**
     * The 26 edition's split at July 1, 2026 is the law's one rate by days: no step a day either side, but for the half
     * dollar each of lines 2M and 2N is written to (the July year's $8,277.26 and $25.48 written $8,277 and $25: $2
     * against the day's $2.74).
     */
    @Test
    void ontariosRateHasNoStepAtJulyFirst() {
        var ontario = new OntarioCorporateTaxModel();
        var june = ProvincialCorporateTaxModel.Case.builder()
                .yearStart(LocalDate.parse("2025-07-01"))
                .yearEnd(LocalDate.parse("2026-06-30"))
                .taxableIncome(new BigDecimal("100000"))
                .provincialTaxableIncome(new BigDecimal("100000"))
                .taxableIncomeInProvinces(new BigDecimal("100000"))
                .activeBusinessIncome(new BigDecimal("100000"))
                .taxableIncomeForSmallBusiness(new BigDecimal("100000"))
                .build();
        var july = june.toBuilder()
                .yearStart(LocalDate.parse("2025-07-02"))
                .yearEnd(LocalDate.parse("2026-07-01"))
                .build();

        assertThat(ontario.of(june).smallBusinessDeduction()).isEqualByComparingTo("8300");
        assertThat(ontario.of(july)
                        .smallBusinessDeduction()
                        .subtract(ontario.of(june).smallBusinessDeduction()))
                .isEqualByComparingTo(
                        // Lines 2M (8.3% over the 364 days before July 1) and 2N (9.3% over the one day after), each
                        // written to the dollar, less the June year's $8,300.
                        dollar("0.083", 364).add(dollar("0.093", 1)).subtract(new BigDecimal("8300")));
    }

    private static BigDecimal dollar(String rate, int days) {
        return new BigDecimal("100000")
                .multiply(new BigDecimal(rate))
                .multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(365), Amounts.MC)
                .setScale(0, RoundingMode.HALF_UP);
    }

    @Provide
    Arbitrary<BigDecimal> amounts() {
        return CorporateTaxArbitraries.amounts();
    }

    @Provide
    Arbitrary<ProvincialCorporateTaxModel.Case> ontarioCases() {
        Arbitrary<LocalDate> starts = Arbitraries.integers()
                .between(0, 365 * 3)
                .map(d -> LocalDate.parse("2024-01-01").plusDays(d));
        return Combinators.combine(
                        starts,
                        Arbitraries.integers().between(30, 365),
                        Combinators.combine(amounts(), amounts(), amounts(), shares())
                                .as(List::of),
                        shares().injectNull(0.5),
                        Arbitraries.of(false, true),
                        amounts())
                .as((start, days, income, share, associated, capital) -> ProvincialCorporateTaxModel.Case.builder()
                        .yearStart(start)
                        .yearEnd(start.plusDays(days - 1))
                        .taxableIncome(income.get(0))
                        .provincialTaxableIncome(income.get(0).multiply(income.get(3)))
                        .taxableIncomeInProvinces(income.get(0))
                        .activeBusinessIncome(income.get(1))
                        .taxableIncomeForSmallBusiness(income.get(2).min(income.get(0)))
                        .associated(associated)
                        .agreementShare(share)
                        .taxableCapitalLastYear(capital.multiply(BigDecimal.valueOf(20)))
                        .build());
    }
}
