package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The passive-income grind (s. 125(5.1)(b): D/$500,000 × 5(E − $50,000)): on a business limit other than $500,000,
 * which no plan reaches, and where it takes the whole limit.
 */
class CorporateTaxTablesTest implements WithAssertions {

    private static final CorporateTaxTables.PassiveIncome PASSIVE = CorporateTaxTables.PassiveIncome.builder()
            .threshold(Money.of(50_000))
            .reductionFactor(Factor.of(5))
            .businessLimitBase(Money.of(500_000))
            .build();

    private static final CorporateTaxTables TABLES = CorporateTaxTables.of(
            CorporateTaxTables.Federal.builder()
                    .businessLimit(Money.of(500_000))
                    .businessLimitGrinds(CorporateTaxTables.Grinds.builder()
                            .taxableCapital(CorporateTaxTables.TaxableCapital.builder()
                                    .from(Money.of(10_000_000))
                                    .to(Money.of(50_000_000))
                                    .build())
                            .passiveIncome(PASSIVE)
                            .build())
                    .build(),
            CorporateTaxTables.Payments.builder().build());

    @Test
    void passiveIncomeGrindsInProportionToTheLimit() {
        // $600,000 × 5 × $50,000 / $500,000 = $300,000 off, where $5 a dollar alone would take $250,000.
        assertThat(reduction(600_000, 100_000)).isEqualTo(Money.of(300_000).toWorking());
        // $300,000 × 5 × $50,000 / $500,000 = $150,000 off.
        assertThat(reduction(300_000, 100_000)).isEqualTo(Money.of(150_000).toWorking());
        // The whole limit at $150,000 whatever the limit.
        assertThat(reduction(600_000, 150_000)).isEqualTo(Money.of(600_000).toWorking());
    }

    @Test
    void passiveIncomeTakesTheWholeLimitAtTheThresholdPlusAFifthOfTheBase() {
        // 5(E − $50,000) = $500,000 at E = $150,000, where G is D.
        assertThat(PASSIVE.eliminatedAt()).isEqualTo(Money.of(150_000));
        assertThat(TABLES.federalBusinessLimit(Money.of(149_999), Money.ZERO))
                .isEqualTo(Money.of(5).toWorking());
    }

    private static WorkingMoney reduction(long limit, long adjustedAggregateInvestmentIncome) {
        return TABLES.passiveIncomeReduction(
                Money.of(limit).toWorking()::times,
                TABLES.passiveIncomeOverThreshold(Money.of(adjustedAggregateInvestmentIncome)));
    }
}
