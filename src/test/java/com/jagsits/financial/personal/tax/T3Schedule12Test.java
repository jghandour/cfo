package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class T3Schedule12Test implements WithAssertions {

    /** The real side: each amount over the inflation index, here 2 (docs/code.md, Money and dates). */
    @Test
    void eachAmountIsDeflated() {
        var nominal = T3Schedule12.builder()
                .netAdjustedTaxableIncome(Money.of(1_000))
                .minimumAmount(Money.of(205))
                .specialForeignTaxCredit(Money.of(30))
                .additionalTaxes(Money.of(80))
                .carryoverApplied(Money.of(20))
                .carryoverForNextYear(Money.of(150))
                .carryoverExpired(Money.of(6))
                .carryoverByYear(Map.of(
                        LocalDate.parse("2024-12-31"), Money.of(70), LocalDate.parse("2026-12-31"), Money.of(80)))
                .build();

        assertThat(nominal.deflate(Factor.of(2)))
                .isEqualTo(T3Schedule12.builder()
                        .netAdjustedTaxableIncome(Money.of(500))
                        .minimumAmount(Money.of("102.50"))
                        .specialForeignTaxCredit(Money.of(15))
                        .additionalTaxes(Money.of(40))
                        .carryoverApplied(Money.of(10))
                        .carryoverForNextYear(Money.of(75))
                        .carryoverExpired(Money.of(3))
                        .carryoverByYear(Map.of(
                                LocalDate.parse("2024-12-31"),
                                Money.of(35),
                                LocalDate.parse("2026-12-31"),
                                Money.of(40)))
                        .build());
    }
}
