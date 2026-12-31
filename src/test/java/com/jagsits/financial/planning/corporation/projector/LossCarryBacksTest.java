package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.T2Schedule53PriorYear;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class LossCarryBacksTest implements WithAssertions {

    @Test
    void priorYearsReturnsImmutableSnapshotUnaffectedByLaterAdditions() {
        var carryBacks = new LossCarryBacks();
        var taxYear = TaxYear.calendar(Year.of(2027));
        var holdco = CorporationId.of("holdco");
        var first = T2Schedule53PriorYear.builder()
                .yearsBefore(1)
                .taxableIncomeBefore(Money.of(5_000))
                .taxableIncomeAfter(Money.ZERO)
                .build();
        var second = T2Schedule53PriorYear.builder()
                .yearsBefore(1)
                .taxableIncomeBefore(Money.ZERO)
                .taxableIncomeAfter(Money.of(3_000))
                .build();

        assertThat(carryBacks.priorYears(taxYear, holdco)).isEmpty();
        carryBacks.addPriorYear(taxYear, holdco, first);
        var snapshot = carryBacks.priorYears(taxYear, holdco);
        int hashBefore = snapshot.hashCode();

        carryBacks.addPriorYear(taxYear, holdco, second);

        assertThat(snapshot).containsExactly(first);
        assertThat(snapshot.hashCode()).isEqualTo(hashBefore);
        assertThat(carryBacks.priorYears(taxYear, holdco)).containsExactly(first, second);
        assertThatThrownBy(() -> snapshot.add(second)).isInstanceOf(UnsupportedOperationException.class);
    }
}
