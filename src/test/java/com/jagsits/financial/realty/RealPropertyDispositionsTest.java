package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.realty.RealPropertyDispositions.DepreciableClassDispositionRequest;
import com.jagsits.financial.realty.RealPropertyDispositions.DepreciableItem;
import com.jagsits.financial.realty.RealPropertyDispositions.SubjacentLand;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class RealPropertyDispositionsTest implements WithAssertions {

    private final RealPropertyDispositions dispositions = new DefaultRealPropertyDispositions();

    @Test
    void principalResidenceExemptionAndPersonalUseFloor() {
        Money floor = Money.of("1000");
        // Full exemption with 1+ rule
        var full = dispositions.personalUseGain(Money.of("500000"), Money.of("200000"), floor, 4, 3, true);
        assertThat(full.exemption()).isEqualByComparingTo(Money.of("300000.00"));
        assertThat(full.capitalGain()).isEqualByComparingTo(Money.ZERO);

        // Not resident in acquisition year: no +1
        var nonRes = dispositions.personalUseGain(Money.of("300000"), Money.of("100000"), floor, 4, 1, false);
        assertThat(nonRes.exemption()).isEqualByComparingTo(Money.of("50000.00"));
        assertThat(nonRes.capitalGain()).isEqualByComparingTo(Money.of("150000.00"));

        // Undesignated -> no exemption; loss -> nil
        var undesignated = dispositions.personalUseGain(Money.of("150000"), Money.of("100000"), floor, 2, 0, true);
        assertThat(undesignated.exemption()).isEqualByComparingTo(Money.ZERO);
        assertThat(undesignated.capitalGain()).isEqualByComparingTo(Money.of("50000.00"));

        var loss = dispositions.personalUseGain(Money.of("500"), Money.of("1500"), floor, 2, 2, true);
        assertThat(loss.exemption()).isEqualByComparingTo(Money.ZERO);
        assertThat(loss.capitalGain()).isEqualByComparingTo(Money.ZERO);

        // Designated only for non-resident year(s): s. 40(2)(b) +1 still applies when resident in acquisition year
        assertThat(dispositions.principalResidenceExemption(Money.of("100000"), 4, 0, true, true))
                .isEqualByComparingTo(Money.of("25000.00"));
        assertThat(dispositions.principalResidenceExemption(Money.of("100000"), 4, 0, true, false))
                .isEqualByComparingTo(Money.ZERO);
        assertThat(dispositions.principalResidenceExemption(Money.of("100000"), 4, 0, false, true))
                .isEqualByComparingTo(Money.ZERO);
    }

    @Test
    void splitIncomeUseRoundsWholeFiguresToCents() {
        var split = dispositions.splitIncomeUse(
                Money.of("600000"), Money.of("400000"), Money.of("300000"), Money.of("250000"), Rate.of("0.4"));
        assertThat(split.personalValue()).isEqualByComparingTo(Money.of("360000.00"));
        assertThat(split.personalCost()).isEqualByComparingTo(Money.of("240000.00"));
        assertThat(split.buildingValue()).isEqualByComparingTo(Money.of("120000.00"));
        assertThat(split.buildingCost()).isEqualByComparingTo(Money.of("100000.00"));
        assertThat(split.landValue()).isEqualByComparingTo(Money.of("120000.00"));
        assertThat(split.landCost()).isEqualByComparingTo(Money.of("60000.00"));
    }

    @Test
    void depreciableClassDispositionsCoverRecaptureTerminalLossAndSection13_21_1() {
        var withLand = dispositions.disposeDepreciableClass(DepreciableClassDispositionRequest.builder()
                .undepreciatedCapitalCost(Money.of("150000"))
                .additions(Money.ZERO)
                .items(List.of(DepreciableItem.builder()
                        .id("b1")
                        .fairMarketValue(Money.of("100000"))
                        .capitalCost(Money.of("180000"))
                        .subjacentLand(SubjacentLand.builder()
                                .id("land")
                                .fairMarketValue(Money.of("200000"))
                                .adjustedCostBase(Money.of("100000"))
                                .capitalGainsWithinThreeYears(Money.of("20000"))
                                .build())
                        .build()))
                .build());
        assertThat(withLand.items().getFirst().deemedProceeds()).isEqualByComparingTo(Money.of("150000.00"));
        assertThat(withLand.landReallocated().get("land")).isEqualByComparingTo(Money.of("50000.00"));
        assertThat(withLand.recapturedCapitalCostAllowance()).isEqualByComparingTo(Money.ZERO);
        assertThat(withLand.terminalLoss()).isEqualByComparingTo(Money.ZERO);

        var notAtArmsLength = dispositions.disposeDepreciableClass(DepreciableClassDispositionRequest.builder()
                .undepreciatedCapitalCost(Money.of("120000"))
                .additions(Money.ZERO)
                .items(List.of(DepreciableItem.builder()
                        .id("b2")
                        .fairMarketValue(Money.of("80000"))
                        .capitalCost(Money.of("100000"))
                        .subjacentLandOwnedNotAtArmsLength(true)
                        .build()))
                .build());
        assertThat(notAtArmsLength.items().getFirst().deemedProceeds()).isEqualByComparingTo(Money.of("100000.00"));
        assertThat(notAtArmsLength.terminalLoss()).isEqualByComparingTo(Money.of("20000.00"));
    }
}
