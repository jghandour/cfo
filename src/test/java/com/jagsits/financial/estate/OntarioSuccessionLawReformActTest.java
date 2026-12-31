package com.jagsits.financial.estate;

import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Succession Law Reform Act s. 17(3)-(5), each condition at its edge (docs/model/estates.md, Readings). */
class OntarioSuccessionLawReformActTest implements WithAssertions {

    private static final LocalDate DEATH = LocalDate.parse("2026-12-31");

    private final OntarioSuccessionLawReformAct act = new OntarioSuccessionLawReformAct(LocalDate.parse("2022-01-01"));

    private boolean revokes(LocalDate apart, @Nullable LocalDate settled) {
        return act.revokesGiftsToSeparatedSpouse(true, apart, settled, DEATH, false);
    }

    @Test
    void threeYearsApartImmediatelyBeforeTheDeath() {
        assertThat(revokes(LocalDate.parse("2024-01-01"), null)).isTrue();
        assertThat(revokes(LocalDate.parse("2024-01-02"), null)).isFalse();
    }

    /** s. 17(5): the three years count only where they began to live apart on or after 2022-01-01. */
    @Test
    void threeYearsApartFromBeforeTheActDontCount() {
        assertThat(revokes(LocalDate.parse("2022-01-01"), null)).isTrue();
        assertThat(revokes(LocalDate.parse("2021-12-31"), null)).isFalse();
    }

    /**
     * s. 17(4)(a)(ii)-(iv): an agreement, order or award before the death, on or after 2022-01-01; the latest given, so
     * an agreement of 2021 followed by an order of 2023 separates them.
     */
    @Test
    void affairsSettled() {
        assertThat(revokes(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-09-01")))
                .isTrue();
        assertThat(revokes(LocalDate.parse("2020-06-30"), LocalDate.parse("2022-01-01")))
                .isTrue();
        assertThat(revokes(LocalDate.parse("2020-06-30"), LocalDate.parse("2021-12-31")))
                .isFalse();
        assertThat(revokes(LocalDate.parse("2026-06-01"), DEATH)).isFalse();
        assertThat(revokes(LocalDate.parse("2020-06-30"), LocalDate.parse("2023-03-01")))
                .isTrue();
    }

    /** s. 17(2)'s contrary intention; the Family Law Act's spouse is married (s. 1(1)). */
    @Test
    void contraryIntentionOrCommonLawKeepTheGifts() {
        LocalDate apart = LocalDate.parse("2022-06-30");
        assertThat(act.revokesGiftsToSeparatedSpouse(true, apart, null, DEATH, true))
                .isFalse();
        assertThat(act.revokesGiftsToSeparatedSpouse(false, apart, null, DEATH, false))
                .isFalse();
    }
}
