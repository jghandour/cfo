package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.funding.Retyped;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A close's retyped parts by the household year they're dated in: a June 30 corporation's year closing in 2028 began
 * July 1, 2027, so a capital dividend it paid on October 1, 2027 found past its CDA (s. 83(2)(a)) is retyped in 2027.
 */
class RetypedByYearTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final Year YEAR = Year.of(2028);

    private static Retyped part(String date, long nonEligible) {
        return Retyped.builder()
                .date(LocalDate.parse(date))
                .moved(Dividends.NONE.toBuilder()
                        .nonEligible(Money.of(nonEligible))
                        .build())
                .build();
    }

    @Test
    void noneRetypedIsNoneInEitherYear() {
        var byYear = RetypedByYear.of(YEAR, Map.of());

        assertThat(byYear.thisYear()).isEmpty();
        assertThat(byYear.yearBefore()).isEmpty();
    }

    @Test
    void everyPartInTheYearIsTheYearsAsGiven() {
        var retyped = Map.of(OPCO, List.of(part("2028-03-01", 100), part("2028-12-31", 50)));

        var byYear = RetypedByYear.of(YEAR, retyped);

        assertThat(byYear.thisYear()).isEqualTo(retyped);
        assertThat(byYear.yearBefore()).isEmpty();
    }

    @Test
    void aPartOfTheYearBeforeIsTheYearBefores() {
        var october = part("2027-10-01", 1_000);
        var march = part("2028-03-01", 100);
        var december = part("2027-12-31", 40);
        var retyped = new LinkedHashMap<CorporationId, List<Retyped>>();
        retyped.put(OPCO, List.of(october, march));
        retyped.put(HOLDCO, List.of(december));

        var byYear = RetypedByYear.of(YEAR, retyped);

        assertThat(byYear.thisYear()).containsExactly(Map.entry(OPCO, List.of(march)));
        assertThat(byYear.yearBefore())
                .containsExactly(Map.entry(OPCO, List.of(october)), Map.entry(HOLDCO, List.of(december)));
    }

    @Test
    void aPartOfAnyEarlierYearThrows() {
        var retyped = Map.of(OPCO, List.of(part("2026-12-31", 100)));

        assertThatIllegalStateException().isThrownBy(() -> RetypedByYear.of(YEAR, retyped));
    }
}
