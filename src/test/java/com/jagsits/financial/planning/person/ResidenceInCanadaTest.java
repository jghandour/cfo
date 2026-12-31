package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.PeriodAbroad;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Boundary tests for {@link ResidenceInCanada#firstNonResidentAtStartOfAny(List)}. */
class ResidenceInCanadaTest implements WithAssertions {

    private static final YearMonth JUNE_2026 = YearMonth.parse("2026-06");

    @Test
    void returningOnFirstOfMonthIsNotYetResidentAtStartOfThatMonth() {
        var period = PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse("2025-01-15"))
                .to(LocalDate.parse("2026-06-01"))
                .build();
        var residence = ResidenceInCanada.of(List.of(period));

        assertThat(residence.firstNonResidentAtStartOfAny(List.of(JUNE_2026))).contains(period);
        assertThat(residence.firstNonResidentAtStartOfAny(List.of(YearMonth.parse("2026-07"))))
                .isEmpty();
    }

    @Test
    void returningOnSecondOfMonthIsNonResidentAtStartOfThatMonth() {
        var period = PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse("2025-01-15"))
                .to(LocalDate.parse("2026-06-02"))
                .build();
        var residence = ResidenceInCanada.of(List.of(period));

        assertThat(residence.firstNonResidentAtStartOfAny(List.of(JUNE_2026))).contains(period);
    }

    @Test
    void returningOnLastDayOfPriorMonthIsResidentAtStartOfNextMonth() {
        var period = PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse("2025-01-15"))
                .to(LocalDate.parse("2026-05-31"))
                .build();
        var residence = ResidenceInCanada.of(List.of(period));

        assertThat(residence.firstNonResidentAtStartOfAny(List.of(JUNE_2026))).isEmpty();
    }

    @Test
    void leavingOnFirstOfMonthIsResidentAtStartOfThatMonthAndNonResidentNextMonth() {
        var period = PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse("2026-06-01"))
                .build();
        var residence = ResidenceInCanada.of(List.of(period));

        assertThat(residence.firstNonResidentAtStartOfAny(List.of(JUNE_2026))).isEmpty();
        assertThat(residence.firstNonResidentAtStartOfAny(List.of(YearMonth.parse("2026-07"))))
                .contains(period);
    }

    @Test
    void absentPeriodsAreIgnored() {
        var absent = PeriodAbroad.builder()
                .type(PeriodAbroad.Type.ABSENT)
                .from(LocalDate.parse("2025-01-15"))
                .to(LocalDate.parse("2026-06-02"))
                .build();
        var residence = ResidenceInCanada.of(List.of(absent));

        assertThat(residence.firstNonResidentAtStartOfAny(List.of(JUNE_2026))).isEmpty();
    }
}
