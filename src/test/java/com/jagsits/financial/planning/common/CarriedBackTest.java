package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CarriedBackTest implements WithAssertions {

    private static final LocalDate LOSS_YEAR = LocalDate.parse("2028-12-31");

    /**
     * A year reassessed for a final return's gifts keeps its held line 34000 through a later year's losses carried to it
     * and through a loss no longer granted (CarryBackBook.notGranted merges a negative loss): a held claim moves only
     * with another.
     */
    @Test
    void aHeldClaimSurvivesLossesMergedInAndTakenBack() {
        var held = CarriedBack.ofGifts(Money.of(44_695), Money.of(5_000), Money.of(44_695));
        var loss = CarriedBack.of(
                LOSS_YEAR,
                Losses.builder()
                        .netCapital(Money.ZERO)
                        .nonCapital(Money.of(30_000))
                        .build());
        var withLoss = held.plus(loss);
        assertThat(withLoss.giftsClaimed()).isEqualTo(Money.of(44_695));
        assertThat(withLoss.gifts()).isEqualTo(Money.of(44_695));
        assertThat(withLoss.estateGifts()).isEqualTo(Money.of(5_000));
        assertThat(withLoss.nonCapital()).isEqualTo(Map.of(LOSS_YEAR, Money.of(30_000)));

        var takenBack = CarriedBack.of(
                LOSS_YEAR,
                Losses.builder()
                        .netCapital(Money.ZERO)
                        .nonCapital(Money.of(-10_000))
                        .build());
        var notGranted = withLoss.plus(takenBack);
        assertThat(notGranted.giftsClaimed()).isEqualTo(Money.of(44_695));
        assertThat(notGranted.nonCapital()).isEqualTo(Map.of(LOSS_YEAR, Money.of(20_000)));

        // The other way round: a loss year first, the gifts' hold merged onto it.
        assertThat(loss.plus(held).giftsClaimed()).isEqualTo(Money.of(44_695));
        // A later hold replaces it.
        assertThat(held.plus(CarriedBack.ofGifts(Money.ZERO, Money.ZERO, Money.of(50_000)))
                        .giftsClaimed())
                .isEqualTo(Money.of(50_000));
        assertThat(CarriedBack.NONE.plus(loss).giftsClaimed()).isNull();
        assertThat(withLoss.netCapital()).isEqualTo(Map.of());
    }
}
