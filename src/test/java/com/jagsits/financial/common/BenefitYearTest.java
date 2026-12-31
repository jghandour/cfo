package com.jagsits.financial.common;

import java.time.Year;
import java.time.YearMonth;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The July-to-June year at its edges: the month before July and July itself. */
class BenefitYearTest implements WithAssertions {

    @Test
    void juneIsInTheYearThatStartedLastJuly() {
        var year = BenefitYear.of(YearMonth.parse("2027-06"));
        assertThat(year.startYear()).isEqualTo(Year.of(2026));
        assertThat(year.baseYear()).isEqualTo(Year.of(2025));
    }

    @Test
    void julyStartsTheYear() {
        var year = BenefitYear.of(YearMonth.parse("2027-07"));
        assertThat(year.startYear()).isEqualTo(Year.of(2027));
        assertThat(year.baseYear()).isEqualTo(Year.of(2026));
        assertThat(year.firstMonth()).isEqualTo(YearMonth.parse("2027-07"));
    }

    @Test
    void twelveMonthsJulyToJune() {
        var months = BenefitYear.starting(Year.of(2026)).months();
        assertThat(months).hasSize(12);
        assertThat(months.getFirst()).isEqualTo(YearMonth.parse("2026-07"));
        assertThat(months.getLast()).isEqualTo(YearMonth.parse("2027-06"));
        assertThat(BenefitYear.starting(Year.of(2026)).next().months().getFirst())
                .isEqualTo(YearMonth.parse("2027-07"));
    }

    @Test
    void jsonRoundTripsAsBareYearAndComparesByStartYear() {
        var year = BenefitYear.starting(Year.of(2026));
        assertThat(Json.mapper().writeValueAsString(year)).isEqualTo("2026");
        assertThat(Json.mapper().readValue("2026", BenefitYear.class)).isEqualTo(year);
        assertThat(year).isLessThan(year.next());
    }
}
