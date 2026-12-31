package com.jagsits.financial.planning.household.projector;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Money;
import java.math.RoundingMode;
import org.junit.jupiter.api.Test;

/**
 * A dividend sized within the room it leaves itself (FundingTiers.atItsOwnTotal): the CDA's room moves with the
 * dividend by the gain or loss on the sale paying it, so the most it can be is where it first passes the room.
 */
class RoomAtItsOwnTotalTest {

    @Test
    void aDividendThatFitsTheRoomItLeavesIsTakenWhole() {
        assertThat(FundingTiers.atItsOwnTotal(
                        Money.of("150.00"),
                        x -> Money.of("100").plus(x.dividedBy(2).toMoney(Money.CENT, RoundingMode.FLOOR))))
                .isEqualTo(Money.of("150.00"));
    }

    @Test
    void aSaleAtAGainRaisesTheRoomByHalfOfWhatItPays() {
        // x <= 100 + x / 2 up to 200.
        assertThat(FundingTiers.atItsOwnTotal(
                        Money.of("500.00"),
                        x -> Money.of("100").plus(x.dividedBy(2).toMoney(Money.CENT, RoundingMode.FLOOR))))
                .isEqualTo(Money.of("200.00"));
    }

    @Test
    void aSaleAtALossLowersIt() {
        // x <= 100 - x / 4 up to 80.
        assertThat(FundingTiers.atItsOwnTotal(
                        Money.of("500.00"),
                        x -> Money.of("100").minus(x.dividedBy(4).toMoney(Money.CENT, RoundingMode.FLOOR))))
                .isEqualTo(Money.of("80.00"));
    }

    @Test
    void noRoomLeavesNone() {
        assertThat(FundingTiers.atItsOwnTotal(Money.of("500.00"), _ -> Money.ZERO))
                .isEqualTo(Money.ZERO);
    }
}
