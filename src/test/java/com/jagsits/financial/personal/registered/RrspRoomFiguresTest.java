package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The room the projection reads (Alex, 2026): unused room $10,000, a pension adjustment reversal of $2,000, a net past
 * service pension adjustment of $500 and $3,000 of contributions not yet deducted.
 */
class RrspRoomFiguresTest implements WithAssertions {

    @Test
    void theRoomAvailableAndTheRoomTheYearOpensWith() {
        var response = RrspTestUtils.calculate(RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1985-04-02"))
                .unusedRoom(Money.of(10_000))
                .unusedContributions(Money.of(3_000))
                .pensionAdjustmentReversal(Money.of(2_000))
                .netPastServicePensionAdjustment(Money.of(500))
                .lastYearEarnedIncome(RrspRequest.EarnedIncome.builder()
                        .employment(Money.of(50_000))
                        .build())
                .build());

        var limit = response.deductionLimit();
        assertThat(limit.newRoom().isPositive()).isTrue();
        // A + B + R - C
        assertThat(limit.limit()).isEqualTo(Money.of(11_500).plus(limit.newRoom()));
        assertThat(limit.availableContributionRoom()).isEqualTo(limit.limit().minus(Money.of(3_000)));
        // A + R - C less the contributions carried in: R and C are in it
        assertThat(limit.openingRoom()).isEqualTo(Money.of(8_500));
        var next = response.nextYearDeductionLimit();
        assertThat(next.availableContributionRoom())
                .isEqualTo(next.limit().minus(response.deduction().carriedForward()));
    }
}
