package com.jagsits.financial.planning.corporation.projector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.corporation.model.Associations;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Where a frozen corporation's closing counts a freezor's dividends (s. 112(7)): Alex froze 80 of his 100 common shares
 * on January 1, 2027 (the other 20 received after it), and holds half the frozen shares left at the closing.
 */
class ClosingFreezeClassesTest {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId FREEZE = ShareClassId.of("freeze");
    private static final ShareClassId GROWTH = ShareClassId.of("growth");
    private static final LocalDate FROZEN_ON = LocalDate.parse("2027-01-01");

    private static ClosingFreezeClasses freeze(boolean redeems) {
        return ClosingFreezeClasses.builder()
                .shareClasses(List.of())
                .otherShareholders(List.of())
                .frozenClass(FREEZE)
                .growthClass(GROWTH)
                .frozenOn(FROZEN_ON)
                .redeems(redeems)
                .costs(Map.of())
                .exchanged(Map.of(
                        ALEX,
                        ClosingFreezeClasses.Exchanged.builder()
                                .frozenParts(Map.of(COMMON, Ratio.of(4, 5)))
                                .left(Ratio.of(1, 2))
                                .oldCost(Money.of(1_000))
                                .build()))
                .build();
    }

    private static List<ClosingFreezeClasses.Received> received(
            ClosingFreezeClasses freeze, ShareClassId declared, LocalDate day, boolean declaredOnIt) {
        return freeze.received(
                ALEX,
                declared,
                day,
                declaredOnIt,
                Dividends.builder()
                        .capital(Money.of(1_000))
                        .eligible(Money.ZERO)
                        .nonEligible(Money.of(100))
                        .build());
    }

    @Test
    void beforeTheFreezeAFrozenSharesDividendIsCarriedOnTheFrozenSharesLeft() {
        var on = received(freeze(false), COMMON, FROZEN_ON.minusDays(1), true);
        assertThat(on).singleElement().satisfies(r -> {
            assertThat(r.shareClassId()).isEqualTo(FREEZE);
            assertThat(r.carried()).isTrue();
            assertThat(r.dividends().capital()).isEqualTo(Money.of(500));
            assertThat(r.dividends().nonEligible()).isEqualTo(Money.of(50));
        });
    }

    @Test
    void sinceTheFreezeAClassPartFrozenSharesItsDividends() {
        // Classic: the common's 80% on the frozen shares, half of them left; 20% on the common not frozen.
        var on = received(freeze(false), COMMON, FROZEN_ON, true);
        assertThat(on)
                .extracting(
                        r -> r.shareClassId(),
                        r -> r.carried(),
                        r -> r.dividends().capital())
                .containsExactly(tuple(FREEZE, false, Money.of(400)), tuple(COMMON, false, Money.of(200)));
        // Redeeming: a dividend declared on the common is the shares not frozen's alone.
        assertThat(received(freeze(true), COMMON, FROZEN_ON, true))
                .singleElement()
                .satisfies(r -> assertThat(r.shareClassId()).isEqualTo(COMMON));
        // Its part of a dividend on no class is shared by the shares as entered, frozen ones and all.
        assertThat(received(freeze(true), COMMON, FROZEN_ON, false)).hasSize(2);
    }

    @Test
    void theFreezesOwnClassesAreTheWindUpsFrozenAndGrowthClasses() {
        assertThat(received(freeze(true), Associations.FROZEN, FROZEN_ON, true))
                .singleElement()
                .satisfies(r -> {
                    assertThat(r.shareClassId()).isEqualTo(FREEZE);
                    assertThat(r.carried()).isFalse();
                    assertThat(r.dividends().capital()).isEqualTo(Money.of(500));
                });
        assertThat(received(freeze(true), Associations.NEW_SHARES, FROZEN_ON, true))
                .singleElement()
                .satisfies(r -> {
                    assertThat(r.shareClassId()).isEqualTo(GROWTH);
                    assertThat(r.dividends().capital()).isEqualTo(Money.of(1_000));
                });
    }

    @Test
    void aDividendOnTheFrozenSharesIsOnThoseHeldThatDayTheClosingCancels() {
        // Redemptions left 80% of Alex's frozen shares on June 30, 2027, and 50% on June 30, 2028.
        var exchange = ClosingFreezeClasses.Exchanged.builder()
                .frozenParts(Map.of(COMMON, Ratio.of(4, 5)))
                .left(Ratio.of(1, 2))
                .oldCost(Money.of(1_000))
                .leftOn(new TreeMap<>(Map.of(
                        LocalDate.parse("2027-06-30"), Ratio.of(4, 5),
                        LocalDate.parse("2028-06-30"), Ratio.of(1, 2))))
                .build();
        var freeze = freeze(true).toBuilder()
                .exchanged(Map.of(ALEX, exchange))
                .frozenHeld(null)
                .build();
        // Before the first redemption, all the frozen shares held: half of them left.
        assertThat(received(freeze, Associations.FROZEN, LocalDate.parse("2027-03-01"), true))
                .singleElement()
                .satisfies(r -> assertThat(r.dividends().capital()).isEqualTo(Money.of(500)));
        // After it, 80% held, of which 0.5 / 0.8 left.
        assertThat(received(freeze, Associations.FROZEN, LocalDate.parse("2027-12-31"), true))
                .singleElement()
                .satisfies(r -> assertThat(r.dividends().capital()).isEqualTo(Money.of(625)));
        // On the last redemption's day, after it: every share held then is left.
        assertThat(received(freeze, Associations.FROZEN, LocalDate.parse("2028-06-30"), true))
                .singleElement()
                .satisfies(r -> assertThat(r.dividends().capital()).isEqualTo(Money.of(1_000)));
    }

    @Test
    void aDividendOnNoClassSharedToAClassPartFrozenIsOnItsSharesHeldThatDay() {
        // After the 2027 redemption Alex's common held 80 of its frozen shares' 80 at 80%: 64 frozen and 20 not, so
        // 64 / 84 of a dividend shared to the common was on the frozen shares, of which 0.5 / 0.8 are left: $476.19 of
        // $1,000; 20 / 84 on the common, $238.10.
        var exchange = ClosingFreezeClasses.Exchanged.builder()
                .frozenParts(Map.of(COMMON, Ratio.of(4, 5)))
                .left(Ratio.of(1, 2))
                .oldCost(Money.of(1_000))
                .leftOn(new TreeMap<>(Map.of(
                        LocalDate.parse("2027-06-30"), Ratio.of(4, 5),
                        LocalDate.parse("2028-06-30"), Ratio.of(1, 2))))
                .build();
        var freeze = freeze(true).toBuilder()
                .exchanged(Map.of(ALEX, exchange))
                .frozenHeld(null)
                .build();
        assertThat(exchange.classHeldOn(Ratio.of(4, 5), LocalDate.parse("2027-12-31")))
                .isEqualByComparingTo(Ratio.of(21, 25));
        assertThat(received(freeze, COMMON, LocalDate.parse("2027-12-31"), false))
                .extracting(r -> r.shareClassId(), r -> r.dividends().capital())
                .containsExactly(tuple(FREEZE, Money.of("476.19")), tuple(COMMON, Money.of("238.10")));
    }

    @Test
    void anHeirCountsTheDividendsTheyReceivedOnTheFrozenSharesTheyHold() {
        // Sam holds Alex's frozen shares as his heir, having exchanged nothing: a dividend declared on them that Sam
        // received is on them (s. 112(3)(a)), of the shares held that day those left; nothing carried (s. 112(7)).
        var sam = PersonId.of("sam");
        var freeze = freeze(true).toBuilder()
                .exchanged(Map.of())
                .frozenHeld(Map.of(
                        sam,
                        ClosingFreezeClasses.FrozenHeld.builder()
                                .left(Ratio.of(1, 2))
                                .leftOn(new TreeMap<>(Map.of(LocalDate.parse("2028-06-30"), Ratio.of(1, 2))))
                                .build()))
                .build();
        assertThat(freeze.received(
                        sam,
                        Associations.FROZEN,
                        LocalDate.parse("2028-03-01"),
                        true,
                        Dividends.builder()
                                .capital(Money.of(1_000))
                                .eligible(Money.ZERO)
                                .nonEligible(Money.ZERO)
                                .build()))
                .singleElement()
                .satisfies(r -> {
                    assertThat(r.shareClassId()).isEqualTo(FREEZE);
                    assertThat(r.carried()).isFalse();
                    assertThat(r.dividends().capital()).isEqualTo(Money.of(500));
                });
        // A dividend before the freeze on the common Sam didn't exchange isn't carried to them.
        assertThat(freeze.received(
                        sam,
                        COMMON,
                        FROZEN_ON.minusDays(1),
                        true,
                        Dividends.builder()
                                .capital(Money.of(1_000))
                                .eligible(Money.ZERO)
                                .nonEligible(Money.ZERO)
                                .build()))
                .singleElement()
                .satisfies(r -> assertThat(r.shareClassId()).isEqualTo(COMMON));
    }
}
