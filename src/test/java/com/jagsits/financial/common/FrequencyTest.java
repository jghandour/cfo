package com.jagsits.financial.common;

import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Semi-monthly dates: a scenario reaches them only through a projection's flows. */
class FrequencyTest implements WithAssertions {

    @Test
    void semiMonthlyFromTheFirstHalf() {
        assertThat(Frequency.SEMI_MONTHLY
                        .paymentDates(LocalDate.parse("2026-01-15"))
                        .limit(5))
                .containsExactly(
                        LocalDate.parse("2026-01-15"),
                        LocalDate.parse("2026-01-30"),
                        LocalDate.parse("2026-02-15"),
                        LocalDate.parse("2026-02-28"),
                        LocalDate.parse("2026-03-15"));
    }

    @Test
    void semiMonthlyFromTheSecondHalf() {
        assertThat(Frequency.SEMI_MONTHLY
                        .paymentDates(LocalDate.parse("2026-01-31"))
                        .limit(5))
                .containsExactly(
                        LocalDate.parse("2026-01-31"),
                        LocalDate.parse("2026-02-16"),
                        LocalDate.parse("2026-02-28"),
                        LocalDate.parse("2026-03-16"),
                        LocalDate.parse("2026-03-31"));
    }

    @Test
    void semiMonthlyIsTwentyFourAYear() {
        assertThat(Frequency.SEMI_MONTHLY
                        .paymentDates(LocalDate.parse("2026-01-05"))
                        .takeWhile(d -> d.getYear() == 2026))
                .hasSize(24);
    }
}
