package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Federal;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class TablesUsedTest implements WithAssertions {

    private static final PublishedTable FEDERAL = table(Federal.FEDERAL, 2026);
    private static final PublishedTable ONTARIO = table(Province.ON, 2026);
    private static final PublishedTable LATER = table(Province.ON, 2027);

    @Test
    void aSumHoldsTheTablesOfBoth() {
        var federal = TablesUsed.of(List.of(FEDERAL));
        var ontario = TablesUsed.of(List.of(ONTARIO));
        var later = TablesUsed.of(List.of(LATER));
        assertThat(federal.plus(ontario).read()).containsExactlyInAnyOrder(FEDERAL, ONTARIO);
        assertThat(federal.plus(later).read()).containsExactlyInAnyOrder(FEDERAL, LATER);
        assertThat(later.plus(ontario).read()).containsExactlyInAnyOrder(LATER, ONTARIO);
        assertThat(federal.plus(TablesUsed.NONE)).isSameAs(federal);
        assertThat(federal.plus(ontario).plus(ontario).read()).containsExactlyInAnyOrder(FEDERAL, ONTARIO);
    }

    @Test
    void summingGathersEveryOnesTables() {
        var federal = TablesUsed.of(List.of(FEDERAL));
        var ontario = TablesUsed.of(List.of(ONTARIO));
        assertThat(Stream.of(federal, ontario, federal, TablesUsed.NONE)
                        .collect(TablesUsed.summing())
                        .read())
                .containsExactlyInAnyOrder(FEDERAL, ONTARIO);
    }

    private static PublishedTable table(Jurisdiction jurisdiction, int year) {
        return PublishedTable.builder()
                .type(ReferenceTable.Type.PERSONAL_TAX)
                .jurisdiction(jurisdiction)
                .year(Year.of(year))
                .status(ReferenceTable.Status.VERIFIED)
                .estimatedFor(Set.of())
                .build();
    }
}
