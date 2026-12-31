package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Withholding by a payment's size (Reg. 103(4): 10% to $5,000, 20% to $15,000, 30% over, Ontario's part with the
 * federal) on a day's withdrawals from one account, which are one payment: a further withdrawal is withheld on with
 * the day's, and none takes more for less. Reached here, not by a scenario: a plan's draws rarely stop inside a tier.
 */
class WithholdingScheduleTest implements WithAssertions {

    private static final WithholdingSchedule TIERS = WithholdingSchedule.builder()
            .limits(List.of(Money.of(5_000), Money.of(15_000)))
            .rates(List.of(Rate.of("0.10"), Rate.of("0.20"), Rate.of("0.30")))
            .build();

    /**
     * $4,900 taken at 10%, then at most $200 more: $5,100 in all would be withheld 20% ($1,020, $530 more than the
     * $490 already), delivering $330 less; the further draw stops at $5,000, $100 more at 10%, $90 delivered.
     */
    @Test
    void aCappedFurtherDrawStopsAtTheTier() {
        var withdrawal = TIERS.withTaken(Money.of(4_900)).forNet(Money.of(500), Money.of(200));

        assertThat(withdrawal.gross()).isEqualTo(Money.of(100));
        assertThat(withdrawal.tax()).isEqualTo(Money.of(10));
        assertThat(withdrawal.net()).isEqualTo(Money.of(90));
    }

    /**
     * A fill of a set gross after $4,900 taken at 10%: $200 more would re-rate the day at 20%, delivering $330 less
     * than nothing; it takes $100, to the tier, $90 delivered. One that delivers anything is taken whole: a fill is for
     * the income.
     */
    @Test
    void aFurtherGrossDrawStopsAtTheTier() {
        var capped = TIERS.withTaken(Money.of(4_900)).forGross(Money.of(200));
        var past = TIERS.withTaken(Money.of(4_900)).forGross(Money.of(2_000));

        assertThat(capped.gross()).isEqualTo(Money.of(100));
        assertThat(capped.net()).isEqualTo(Money.of(90));
        assertThat(past.gross()).isEqualTo(Money.of(2_000));
        assertThat(past.net())
                .isEqualTo(Money.of(2_000)
                        .minus(Money.of(6_900)
                                .times(Rate.of("0.20"))
                                .minus(Money.of(490).toWorking())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
    }

    /**
     * One withdrawal capped at $5,400: $5,400 at 20% delivers $4,320, $5,000 at 10% $4,500, so it takes $5,000.
     */
    @Test
    void aCappedDrawNeverTakesMoreForLess() {
        var withdrawal = TIERS.forNet(Money.of(4_838), Money.of(5_400));

        assertThat(withdrawal.gross()).isEqualTo(Money.of(5_000));
        assertThat(withdrawal.net()).isEqualTo(Money.of(4_500));
    }

    /**
     * A day's second draw is withheld on with the first (lif-unlock's 2026 RRSP draw): $3,547.66 delivered from
     * $3,941.84 at 10%, then $1,290.47 more, one payment delivering $4,838.13, which takes $6,047.66, over $5,000, so
     * 20% on all of it, the day's tax written to the cent and each draw delivering what it's asked.
     */
    @Test
    void aFurtherDrawIsWithheldOnWithTheDays() {
        var first = TIERS.forNet(Money.of("3547.66"), Money.of(50_000));
        var second = TIERS.withTaken(first.gross()).forNet(Money.of("1290.47"), Money.of(50_000));

        Money total = first.gross().plus(second.gross());
        assertThat(first.tax().plus(second.tax()))
                .isEqualTo(total.times(Rate.of("0.20")).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        assertThat(first.net().plus(second.net())).isEqualTo(Money.of("4838.13"));
    }

    /** One rate a tier: a rate for each limit and one past the last. */
    @Test
    void aScheduleHasOneRateForEachTier() {
        assertThatThrownBy(() -> WithholdingSchedule.builder()
                        .limits(List.of(Money.of(5_000), Money.of(15_000)))
                        .rates(List.of(Rate.of("0.10"), Rate.of("0.20")))
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("One rate per tier: 2 limits, 2 rates");
        assertThat(WithholdingSchedule.NONE.on(Money.of(50_000))).isEqualTo(Money.ZERO);
    }

    /**
     * Reg. 103(6)(d.1): nothing on the rest of a fund's minimum, then the rate of what is past it on all of that. With
     * $3,000 of the minimum left: $4,000 is $1,000 past it, $100 at 10%; after $2,000 taken that day, $4,000 more makes
     * $3,000 past it, $300, none of it the earlier $2,000's; $9,000 is $6,000 past it, 20%, $1,200.
     */
    @Test
    void theExemptPartIsNotWithheldOn() {
        var fund = TIERS.withExempt(Money.of(3_000));

        assertThat(fund.on(Money.of(3_000))).isEqualTo(Money.ZERO);
        assertThat(fund.on(Money.of(4_000))).isEqualTo(Money.of(100));
        assertThat(fund.withTaken(Money.of(2_000)).on(Money.of(4_000))).isEqualTo(Money.of(300));
        assertThat(fund.on(Money.of(9_000))).isEqualTo(Money.of(1_200));
        assertThat(fund.netOf(Money.of(9_000))).isEqualTo(Money.of(7_800));
        // $5,000 past it at 10% ($500), then a cent more at 20% on all of it ($1,000): $8,000.01 delivers $500 less.
        assertThat(fund.netOf(Money.of(8_000))).isEqualTo(Money.of(7_500));
        assertThat(fund.netOf(Money.of("8000.01"))).isEqualTo(Money.of("7000.01"));
    }

    /**
     * The sizes of a further withdrawal at which the withholding changes: the rest of the exempt part, then each
     * tier's limit past it, less what the day has taken; none where nothing is ever withheld.
     */
    @Test
    void theBreaksOfAFurtherWithdrawal() {
        assertThat(WithholdingSchedule.NONE.breaks()).isEmpty();
        assertThat(TIERS.breaks()).containsExactly(Money.of(5_000), Money.of(15_000));
        assertThat(TIERS.withExempt(Money.of(3_000)).withTaken(Money.of(1_000)).breaks())
                .containsExactly(Money.of(2_000), Money.of(7_000), Money.of(17_000));
        assertThat(TIERS.withExempt(Money.of(3_000)).withTaken(Money.of(3_000)).breaks())
                .containsExactly(Money.of(5_000), Money.of(15_000));
        assertThat(TIERS.withExempt(Money.of(3_000)).withTaken(Money.of(8_000)).breaks())
                .containsExactly(Money.of(10_000));
    }

    /**
     * $5,000 taken at 10%: any more re-rates the day at 20%. $50 more would cost $510 of tax, so a draw for $100 of net
     * capped at $50 takes nothing, as does a fill of $50; uncapped, $100 more of net is $4,600 in all, $5,750 at 20%, a
     * further $750 ($650 of it tax).
     */
    @Test
    void aFurtherDrawThatWouldDeliverLessThanNothingTakesNothing() {
        var atTheTier = TIERS.withTaken(Money.of(5_000));

        var capped = atTheTier.forNet(Money.of(100), Money.of(50));
        assertThat(capped.gross()).isEqualTo(Money.ZERO);
        assertThat(capped.tax()).isEqualTo(Money.ZERO);
        var fill = atTheTier.forGross(Money.of(50));
        assertThat(fill.gross()).isEqualTo(Money.ZERO);
        assertThat(fill.tax()).isEqualTo(Money.ZERO);
        var uncapped = atTheTier.forNet(Money.of(100), Money.of(50_000));
        assertThat(uncapped.gross()).isEqualTo(Money.of(750));
        assertThat(uncapped.tax()).isEqualTo(Money.of(650));
        assertThat(uncapped.net()).isEqualTo(Money.of(100));
        // Nothing available, or nothing asked: nothing taken.
        assertThat(atTheTier.forNet(Money.of(100), Money.of(-5)).gross()).isEqualTo(Money.ZERO);
        assertThat(TIERS.forNet(Money.ZERO, Money.of(1_000)).gross()).isEqualTo(Money.ZERO);
    }

    /**
     * The gross that delivers a net at its own size's rate: $4,500 is $5,000 at 10%; $4,600 would be $5,111.11 at 10%,
     * past the tier, so $5,750 at 20%; $12,100 would be $15,125 at 20%, past the next, so $17,285.71 at 30%.
     */
    @Test
    void aNetIsGrossedUpAtItsOwnSizesRate() {
        assertThat(TIERS.grossUp(Money.of(4_500))).isEqualTo(Money.of(5_000));
        assertThat(TIERS.grossUp(Money.of(4_600))).isEqualTo(Money.of(5_750));
        assertThat(TIERS.grossUp(Money.of(12_100))).isEqualTo(Money.of("17285.71"));
        assertThat(TIERS.forNet(Money.of(4_500), Money.of(50_000)).gross()).isEqualTo(Money.of(5_000));
        assertThat(TIERS.forNet(Money.of(4_600), Money.of(50_000)).gross()).isEqualTo(Money.of(5_750));
    }

    /**
     * With the rest of a minimum exempt ($3,000): a net of $2,000 is all exempt, no tax; $7,500 is the $3,000 and
     * $4,500 past it, $5,000 at 10%, $8,000 in all with $500 of tax; capped at $2,500 available it takes the $2,500
     * alone.
     */
    @Test
    void aDrawForANetTakesTheExemptPartFirst() {
        var fund = TIERS.withExempt(Money.of(3_000));

        var exempt = fund.forNet(Money.of(2_000), Money.of(50_000));
        assertThat(exempt.gross()).isEqualTo(Money.of(2_000));
        assertThat(exempt.tax()).isEqualTo(Money.ZERO);
        var past = fund.forNet(Money.of(7_500), Money.of(50_000));
        assertThat(past.gross()).isEqualTo(Money.of(8_000));
        assertThat(past.tax()).isEqualTo(Money.of(500));
        var capped = fund.forNet(Money.of(7_500), Money.of(2_500));
        assertThat(capped.gross()).isEqualTo(Money.of(2_500));
        assertThat(capped.tax()).isEqualTo(Money.ZERO);
    }

    /**
     * A draw's tax is written to the cent, so the gross is moved by the cent it leaves the net short or over: $100.01
     * of net is $111.12 at 10% ($11.112, written $11.11), delivering $100.01; $0.05 is $0.06 less $0.01.
     */
    @Test
    void aDrawDeliversItsNetWithItsTaxWrittenToTheCent() {
        var withdrawal = TIERS.forNet(Money.of("100.01"), Money.of(50_000));
        assertThat(withdrawal.gross()).isEqualTo(Money.of("111.12"));
        assertThat(withdrawal.tax()).isEqualTo(Money.of("11.11"));
        assertThat(withdrawal.net()).isEqualTo(Money.of("100.01"));

        var cents = TIERS.forNet(Money.of("0.05"), Money.of(50_000));
        assertThat(cents.gross()).isEqualTo(Money.of("0.06"));
        assertThat(cents.net()).isEqualTo(Money.of("0.05"));
    }

    /**
     * Where a tier's limit delivers less than the fill itself, the fill isn't cut back to it: with nothing withheld to
     * $1,000, 99% to $2,000 and 97% past it, $1,050 more after $1,000 taken costs $1,988.50 of tax ($938.50 less than
     * nothing), stopping at the limit $1,980 ($980 less): neither delivers, so nothing is taken.
     */
    @Test
    void aFillIsNotCutBackToATierThatDeliversLess() {
        var steep = WithholdingSchedule.builder()
                .limits(List.of(Money.of(1_000), Money.of(2_000)))
                .rates(List.of(Rate.ZERO, Rate.of("0.99"), Rate.of("0.97")))
                .taken(Money.of(1_000))
                .build();

        assertThat(steep.forGross(Money.of(1_050)).gross()).isEqualTo(Money.ZERO);
        assertThat(steep.forGross(Money.of(1_050)).tax()).isEqualTo(Money.ZERO);
    }

    /**
     * Where no size delivers the net (rates that fall with size: 50% to $11,900, 10% past it, where $6,000 of net would
     * take $12,000 at 50%, past the tier, or $6,666.67 at 10%, short of it), the draw is moved toward it while its rate
     * holds, by what each try leaves short: $6,666.67 delivers $3,333.33, then $9,333.34, $10,666.67, $11,333.34 and
     * $11,666.67, the last of the moves, with $5,833.34 of tax.
     */
    @Test
    void aDrawNoSizeDeliversIsMovedTowardItsNetWhileItsRateHolds() {
        var falling = WithholdingSchedule.builder()
                .limits(List.of(Money.of(11_900)))
                .rates(List.of(Rate.of("0.50"), Rate.of("0.10")))
                .build();

        var withdrawal = falling.forNet(Money.of(6_000), Money.of(50_000));

        assertThat(withdrawal.gross()).isEqualTo(Money.of("11666.67"));
        assertThat(withdrawal.tax()).isEqualTo(Money.of("5833.34"));
    }

    /**
     * Of the totals tried, the least that delivers the net. With 10% to $500, 59% to $900, 60% to $2,000 and 59% past
     * it, $810 of net has no size of its own ($2,025 at 60% is past that tier, $1,975.61 at 59% short of the next), and
     * the first try, $2,025 at its own 59%, delivers $830.25, $20.25 too much: moved down by it, $2,004.75 delivers
     * $821.95 ($1,182.80 of tax), still enough, and a further move would leave the tier.
     */
    @Test
    void aDrawThatDeliversTooMuchIsMovedDownWhileItsRateHolds() {
        var uneven = WithholdingSchedule.builder()
                .limits(List.of(Money.of(500), Money.of(900), Money.of(2_000)))
                .rates(List.of(Rate.of("0.10"), Rate.of("0.59"), Rate.of("0.60"), Rate.of("0.59")))
                .build();

        var withdrawal = uneven.forNet(Money.of(810), Money.of(50_000));

        assertThat(withdrawal.gross()).isEqualTo(Money.of("2004.75"));
        assertThat(withdrawal.tax()).isEqualTo(Money.of("1182.80"));
    }

    /**
     * A fill that would deliver less than nothing stops at a tier's limit that delivers no less, the larger of two
     * that deliver the same (a fill is for the income). Nothing withheld to $1,000, 50% to $2,000, 99% past it, $500
     * taken: $1,600 more would cost $2,079; $500 more (to $1,000) delivers $500, and $1,500 more (to $2,000, $1,000 of
     * tax) $500 too, so $1,500 is taken.
     */
    @Test
    void ofTwoTiersThatDeliverTheSameAFillTakesTheLarger() {
        var steep = WithholdingSchedule.builder()
                .limits(List.of(Money.of(1_000), Money.of(2_000)))
                .rates(List.of(Rate.ZERO, Rate.of("0.50"), Rate.of("0.99")))
                .taken(Money.of(500))
                .build();

        var fill = steep.forGross(Money.of(1_600));

        assertThat(fill.gross()).isEqualTo(Money.of(1_500));
        assertThat(fill.tax()).isEqualTo(Money.of(1_000));
    }

    /**
     * Capped at $5,625, a draw for $4,600 of net: $5,625 at 20% delivers $4,500, no more than $5,000 at 10%, so it
     * takes $5,000: never more for the same.
     */
    @Test
    void aCappedDrawNeverTakesMoreForTheSame() {
        var withdrawal = TIERS.forNet(Money.of(4_600), Money.of(5_625));

        assertThat(withdrawal.gross()).isEqualTo(Money.of(5_000));
        assertThat(withdrawal.tax()).isEqualTo(Money.of(500));
    }

    /**
     * A fill that delivers exactly nothing is still taken, as one that delivers anything is (a fill is for the income):
     * nothing withheld to $1,000, 50% to $2,000, 90% past it, $1,000 taken. $1,500 more would cost $2,250; $1,000 more
     * (to $2,000) costs $1,000, delivering nil, and is taken.
     */
    @Test
    void aFillToATierThatDeliversNilIsTaken() {
        var steep = WithholdingSchedule.builder()
                .limits(List.of(Money.of(1_000), Money.of(2_000)))
                .rates(List.of(Rate.ZERO, Rate.of("0.50"), Rate.of("0.90")))
                .taken(Money.of(1_000))
                .build();

        var fill = steep.forGross(Money.of(1_500));

        assertThat(fill.gross()).isEqualTo(Money.of(1_000));
        assertThat(fill.tax()).isEqualTo(Money.of(1_000));
    }
}
