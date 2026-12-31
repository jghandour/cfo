package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.business.RunningCost;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** What the normalizer fills in a plan's corporation. */
class DefaultCorporationNormalizerTest implements WithAssertions {

    private final CorporationNormalizer normalizer = new DefaultCorporationNormalizer();

    private final Corporation holdco = Corporation.builder()
            .id(CorporationId.of("holdco"))
            .runningCosts(List.of(RunningCost.builder()
                    .amount(PlanAmount.Fixed.builder().value(Money.of(1200)).build())
                    .build()))
            .build();

    @Test
    void anUndatedRunningCostRunsFromItsTaxationYearsFirstDay() {
        var june = holdco.withTaxYearEnd(MonthDay.parse("--06-30"));

        var normalized =
                normalizer.normalize(june, Set.of(), LocalDate.parse("2027-03-01"), Province.DEFAULT, List.of());

        assertThat(normalized.value().getRunningCosts().getFirst().findStarts())
                .contains(PlanDate.of(LocalDate.parse("2026-07-01")));
    }

    @Test
    void withNoYearEndItRunsFromTheStartYearsJanuary1() {
        var normalized =
                normalizer.normalize(holdco, Set.of(), LocalDate.parse("2027-03-01"), Province.DEFAULT, List.of());

        assertThat(normalized.value().getRunningCosts().getFirst().findStarts())
                .contains(PlanDate.of(LocalDate.parse("2027-01-01")));
    }
}
