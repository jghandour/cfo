package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.household.funding.RedemptionSplit;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class FreezeRedemptionTrackerTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final PersonId KID = PersonId.of("kid");
    private static final LocalDate JAN_15 = LocalDate.parse("2026-01-15");
    private static final LocalDate JUN_15 = LocalDate.parse("2026-06-15");
    private static final LocalDate DEC_01 = LocalDate.parse("2026-12-01");

    private final CorporateTaxCalculator corporateTaxCalculator = PlanningTestUtils.corporateTaxCalculator();
    private final AssociationCalculator associationCalculator = PlanningTestUtils.associationCalculator();

    @Test
    void proratesPaidUpCapitalAcrossMultiplePartialAndFinalRedemptions() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 200000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 200000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 500000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 600000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        var first = paid(tracker, ALEX, Money.of(100_000), JAN_15);
        assertThat(first.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
        assertThat(first.statedCapitalRemoved()).isEqualTo(Money.of(40_000));
        assertThat(first.deemedDividend()).isEqualTo(Money.of(60_000));
        assertThat(first.ordinaryDividend()).isEqualTo(Money.ZERO);
        assertThat(first.shareGainOrLoss()).isEqualTo(Money.ZERO);

        var second = paid(tracker, ALEX, Money.of(100_000), JUN_15);
        assertThat(second.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
        assertThat(second.deemedDividend()).isEqualTo(Money.of(60_000));
        assertThat(second.shareGainOrLoss()).isEqualTo(Money.ZERO);

        var finalRedemption = paid(tracker, ALEX, Money.of(300_000), DEC_01);
        assertThat(finalRedemption.paidUpCapitalReturned()).isEqualTo(Money.of(120_000));
        assertThat(finalRedemption.deemedDividend()).isEqualTo(Money.of(180_000));
        assertThat(finalRedemption.shareGainOrLoss()).isEqualTo(Money.ZERO);

        tracker.endYear(Year.of(2026));
        var recorded = tracker.snapshots().get(HOLDCO).get(Year.of(2026));
        assertThat(recorded.paidUpCapitalRemoved()).isEqualTo(Money.of(200_000));
        assertThat(recorded.costBaseRemoved()).containsEntry(ALEX, Money.of(200_000));
        // What each redemption day left of Alex's frozen shares: what a dividend on them that day was received on.
        assertThat(recorded.valueLeft().get(ALEX))
                .containsExactly(
                        entry(JAN_15, Money.of(400_000)), entry(JUN_15, Money.of(300_000)), entry(DEC_01, Money.ZERO));
    }

    @Test
    void capsProceedsAtCashWhenPucExceedsFmvAndDeniesAffiliatedLossUntilFullUnaffiliatedRedemption() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 250000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 10, "adjustedCostBase": 100}],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        // Redeem 40%: legal PUC removed = $100k, cash = $40k -> deemed dividend $0, s. 54(j) proceeds $40k, ACB $60k.
        // Because Alex still controls HoldCo after the redemption, s. 40(3.6)(a) denies the -$20k loss and (b) adds it
        // back to Alex's remaining frozen shares ($90k + $20k = $110k remaining ACB).
        RedemptionSplit partial = paid(tracker, ALEX, Money.of(40_000), JAN_15);
        assertThat(partial.statedCapitalRemoved()).isEqualTo(Money.of(100_000));
        assertThat(partial.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
        assertThat(partial.deemedDividend()).isEqualTo(Money.ZERO);
        assertThat(partial.shareGainOrLoss()).isEqualTo(Money.ZERO);

        // Redeem the remaining 60% ($60k cash): legal PUC removed = $150k, proceeds = $60k, remaining ACB = $110k ->
        // -$50k
        // loss. Immediately after, Alex holds zero shares while adult Kid owns 100% of HoldCo (not affiliated under
        // s. 251.1: parent is related under s. 251(2), not affiliated!), so the -$50k capital loss is recognized.
        RedemptionSplit finalRedemption = paid(tracker, ALEX, Money.of(60_000), JUN_15);
        assertThat(finalRedemption.statedCapitalRemoved()).isEqualTo(Money.of(150_000));
        assertThat(finalRedemption.paidUpCapitalReturned()).isEqualTo(Money.of(60_000));
        assertThat(finalRedemption.deemedDividend()).isEqualTo(Money.ZERO);
        assertThat(finalRedemption.shareGainOrLoss()).isEqualTo(Money.of(-50_000));

        tracker.endYear(Year.of(2026));
        var recorded = tracker.snapshots().get(HOLDCO).get(Year.of(2026));
        assertThat(recorded.paidUpCapitalRemoved()).isEqualTo(Money.of(250_000));
        assertThat(recorded.costBaseRemoved()).containsEntry(ALEX, Money.of(150_000));
    }

    @Test
    void allocatesDeniedLossProportionallyByFmvAcrossRemainingFrozenAndNewSharesOwnedByFreezor() {
        // Spouse Sam (100% of new common shares) controls HoldCo alongside Alex, or Alex holds both frozen & new
        // shares.
        // Here Alex holds all remaining frozen shares ($60k FMV) plus 50% of new common shares (total assets after $40k
        // redemption = $160k -> $100k common equity -> Alex's 50% new shares = $50k FMV). Denied loss = $20k split
        // 60k : 50k = 6/11 : 5/11 -> $10,909.09 to FROZEN and $9,090.91 to NEW_SHARES.
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 250000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [
                      {"holderId": "p1", "shares": 50, "adjustedCostBase": 50},
                      {"holderId": "kid", "shares": 50, "adjustedCostBase": 50}
                    ],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        RedemptionSplit partial = paid(tracker, ALEX, Money.of(40_000), JAN_15);
        assertThat(partial.shareGainOrLoss()).isEqualTo(Money.ZERO);

        tracker.endYear(Year.of(2026));
        var recorded = tracker.snapshots().get(HOLDCO).get(Year.of(2026));
        Money bumpToNew = recorded.costBaseAdded().getOrDefault(ALEX, Map.of()).get(Associations.NEW_SHARES);
        Money removedFromFrozen = recorded.costBaseRemoved().get(ALEX);
        // Initial ACB $150k - $60k redeemed + $10,909.09 bumped back to FROZEN => net removed = $49,090.91.
        assertThat(bumpToNew).isEqualTo(Money.of("9090.91"));
        assertThat(removedFromFrozen).isEqualTo(Money.of("49090.91"));
        assertThat(bumpToNew.plus(Money.of("10909.09"))).isEqualTo(Money.of(20_000));
    }

    @Test
    void addsTheLossLessTheDividendsOnTheSharesRedeemedToTheCostOfThoseLeftWhereAffiliated() {
        // s. 112(3)(a) before s. 40(3.6): a $40,000 redemption of $100,000 of frozen shares (paid-up capital $100, cost
        // $150,000) returns $40 of paid-up capital and deems a $39,960 dividend, typed $30,000 capital and $9,960
        // non-eligible; the loss, $40 less $60,000, is $59,960, less the lesser of $30,000 and $59,960 less $9,960:
        // $29,960. Alex, holding half the new shares beside the frozen ones left, is affiliated: (a) denies it, (b)
        // adds
        // it by the shares' values immediately after, $60,000 frozen and $50,000 new ($160,000 left less $60,000,
        // half).
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [
                      {"holderId": "p1", "shares": 50, "adjustedCostBase": 50},
                      {"holderId": "kid", "shares": 50, "adjustedCostBase": 50}
                    ],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        var split = tracker.redeem(HOLDCO, ALEX, Money.of(40_000), JAN_15);
        assertThat(split.deemedDividend()).isEqualTo(Money.of(39_960));
        var typed = tracker.typed(
                HOLDCO,
                ALEX,
                split,
                Dividends.builder()
                        .capital(Money.of(30_000))
                        .eligible(Money.ZERO)
                        .nonEligible(Money.of(9_960))
                        .build(),
                true);
        assertThat(typed.shareGainOrLoss()).isEqualTo(Money.ZERO);

        tracker.endYear(Year.of(2026));
        var recorded = tracker.snapshots().get(HOLDCO).get(Year.of(2026));
        assertThat(recorded.costBaseAdded().getOrDefault(ALEX, Map.of()).get(Associations.NEW_SHARES))
                .isEqualTo(Money.of("13618.18"));
        // $150,000 less the $60,000 redeemed, plus $16,341.82 back.
        assertThat(recorded.costBaseRemoved()).containsEntry(ALEX, Money.of("43658.18"));

        // The year pays $10,000 of the capital taxable instead: (i) $20,000, (ii) $59,960 less $19,960, $40,000; the
        // loss $39,960 denied and added by the same values, shared at the cent once: $21,796.36 frozen, $18,163.64 new.
        var retyped = new IdentityHashMap<RedemptionSplit, Dividends>();
        retyped.put(
                typed,
                Dividends.builder()
                        .capital(Money.of(20_000))
                        .eligible(Money.ZERO)
                        .nonEligible(Money.of(19_960))
                        .build());
        var resettled = tracker.resettled(HOLDCO, retyped);
        assertThat(resettled.splits().get(typed).shareGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(resettled.gainsMoved()).isEmpty();
        tracker.endYear(Year.of(2026));
        var again = tracker.snapshots().get(HOLDCO).get(Year.of(2026));
        assertThat(again.costBaseAdded().getOrDefault(ALEX, Map.of()).get(Associations.NEW_SHARES))
                .isEqualTo(Money.of("18163.64"));
        assertThat(again.costBaseRemoved()).containsEntry(ALEX, Money.of("38203.64"));
    }

    @Test
    void aRetypesAdditionGoesOnTheSharesLeftRightAfterItsRedemptionSoALaterOneTakesIt() {
        // As above: January 15's $40,000 redemption's $29,960 loss, denied, adds $16,341.82 to the frozen shares left
        // ($106,341.82). June 15 redeems them all for $60,000: $60 of paid-up capital, a $59,940 non-eligible
        // dividend; the loss, $60 less $106,341.82, $106,281.82, no capital dividend on them to take off. The year
        // then pays $10,000 of January's capital taxable: its loss $39,960, added $21,796.36 to the frozen shares
        // left right after it (s. 40(3.6)(b): those owned immediately after), so June's takes $111,796.36 of cost:
        // a loss of $111,736.36, $5,454.54 more.
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [
                      {"holderId": "p1", "shares": 50, "adjustedCostBase": 50},
                      {"holderId": "kid", "shares": 50, "adjustedCostBase": 50}
                    ],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        var january = tracker.typed(
                HOLDCO,
                ALEX,
                tracker.redeem(HOLDCO, ALEX, Money.of(40_000), JAN_15),
                Dividends.builder()
                        .capital(Money.of(30_000))
                        .eligible(Money.ZERO)
                        .nonEligible(Money.of(9_960))
                        .build(),
                true);
        var june = paid(tracker, ALEX, Money.of(60_000), JUN_15);
        assertThat(june.deemedDividend()).isEqualTo(Money.of(59_940));
        assertThat(june.shareGainOrLoss()).isEqualTo(Money.of("-106281.82"));
        tracker.endYear(Year.of(2026));

        var retyped = new IdentityHashMap<RedemptionSplit, Dividends>();
        retyped.put(
                january,
                Dividends.builder()
                        .capital(Money.of(20_000))
                        .eligible(Money.ZERO)
                        .nonEligible(Money.of(19_960))
                        .build());
        var resettled = tracker.resettled(HOLDCO, retyped);
        assertThat(resettled.splits().get(june).shareGainOrLoss()).isEqualTo(Money.of("-111736.36"));
        assertThat(resettled.gainsMoved()).containsExactly(entry(ALEX, Money.of("-5454.54")));
    }

    @Test
    void countsThePlansDividendsBeforeTheFreezeAndOnNoClassAgainstARedemptionsLoss() {
        // Alex froze his 100 common (paid-up capital $100, cost $150,000) on January 1, 2027 for $100,000, Kid taking
        // the new shares. In 2026 he received a $20,000 capital dividend declared on the common and $10,000
        // non-eligible on no class (all his shares common): received on the shares he exchanged, so on the frozen
        // ones (s. 112(7)(a)). On March 1, 2027 the plan pays him $5,000 non-eligible on no class, on the frozen
        // shares he holds that day, all his shares. On June 15 HoldCo redeems them all for $100,000: $100 of paid-up
        // capital, a $99,900 non-eligible dividend (s. 84(3)). The loss, $100 less $150,000, $149,900, is less the
        // lesser of (i) $20,000 and (ii) $149,900 less $114,900 of taxable dividends, $35,000: $129,900.
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2027-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.receivedOnShares(_ -> List.of(
                received(LocalDate.parse("2026-06-01"), ShareClassId.of("common"), Money.of(20_000), Money.ZERO),
                received(LocalDate.parse("2026-09-01"), null, Money.ZERO, Money.of(10_000))));
        tracker.startYear(
                Year.of(2027),
                () -> soFar(),
                List.of(received(LocalDate.parse("2027-03-01"), null, Money.ZERO, Money.of(5_000))));

        var split = tracker.redeem(HOLDCO, ALEX, Money.of(100_000), LocalDate.parse("2027-06-15"));
        assertThat(split.deemedDividend()).isEqualTo(Money.of(99_900));
        var typed = tracker.typed(
                HOLDCO,
                ALEX,
                split,
                Dividends.builder()
                        .capital(Money.ZERO)
                        .eligible(Money.ZERO)
                        .nonEligible(Money.of(99_900))
                        .build(),
                true);
        assertThat(typed.shareGainOrLoss()).isEqualTo(Money.of(-129_900));
    }

    private static DividendReceived received(
            LocalDate day, @Nullable ShareClassId declared, Money capital, Money nonEligible) {
        return DividendReceived.builder()
                .personId(ALEX)
                .payerId(HOLDCO)
                .date(day)
                .shareClassId(declared)
                .dividends(Dividends.builder()
                        .capital(capital)
                        .eligible(Money.ZERO)
                        .nonEligible(nonEligible)
                        .build())
                .build();
    }

    @Test
    void takesTheLossOfARedemptionWithItsDividendAsRetyped() {
        // s. 112(3)(a) reads the deemed dividend's kinds as the year paid them: a $59,960 loss less the lesser of
        // $30,000 capital and $59,960 less $9,960 is $29,960; with $10,000 of the capital paid non-eligible instead,
        // less the lesser of $20,000 and $40,000: $39,960.
        var redeemed = RedemptionSplit.RedeemedShares.builder()
                .gainOrLoss(Money.of(-59_960))
                .received(Dividends.NONE)
                .carried(Dividends.NONE)
                .carriedCost(Money.ZERO)
                .build();
        var split = RedemptionSplit.ZERO.toBuilder()
                .deemedDividend(Money.of(39_960))
                .redeemed(redeemed)
                .build();
        var asPaid = split.typed(Dividends.builder()
                .capital(Money.of(30_000))
                .eligible(Money.ZERO)
                .nonEligible(Money.of(9_960))
                .build());
        assertThat(asPaid.shareGainOrLoss()).isEqualTo(Money.of(-29_960));
        var asRetyped = asPaid.typed(Dividends.builder()
                .capital(Money.of(20_000))
                .eligible(Money.ZERO)
                .nonEligible(Money.of(19_960))
                .build());
        assertThat(asRetyped.shareGainOrLoss()).isEqualTo(Money.of(-39_960));
    }

    @Test
    void realizesCapitalGainWhenPucExceedsAdjustedCostBaseAndSplitsMixedOrdinaryDividendPastRoom() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 200000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 50000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 500000
                  },
                  "freezePayouts": {"_type": "WASTING", "redeemUpTo": 100000},
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 600000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        // Room is $100,000; pay $150,000 cash -> $100,000 redeemed ($40k PUC + $60k deemed div) + $50,000 ordinary div.
        // ACB removed = 20% of $50k = $10k; s. 54(j) proceeds = $40k -> $30k capital gain.
        var split = paid(tracker, ALEX, Money.of(150_000), JUN_15);
        assertThat(split.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
        assertThat(split.deemedDividend()).isEqualTo(Money.of(60_000));
        assertThat(split.ordinaryDividend()).isEqualTo(Money.of(50_000));
        assertThat(split.totalDividend()).isEqualTo(Money.of(110_000));
        assertThat(split.shareGainOrLoss()).isEqualTo(Money.of(30_000));
    }

    @Test
    void averagesAdjustedCostBaseAcrossOwnAndInheritedFrozenSharesUnderSection47() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 150000}],
                  "shareholders": [
                    {
                      "holderId": "p1",
                      "holdings": [{"shareClassId": "common", "shares": 50, "adjustedCostBase": 60000}]
                    },
                    {
                      "holderId": "p2",
                      "holdings": [{"shareClassId": "common", "shares": 50, "adjustedCostBase": 120000}]
                    }
                  ],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 50, "adjustedCostBase": 100}],
                    "value": 600000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 700000}]
                }
                """);
        var events = LifeEvents.of(List.of(
                birth(ALEX, 1966),
                birth(SAM, 1968),
                birth(KID, 1995),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("1995-06-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2027-12-31"))
                        .build(),
                death(SAM, 2050)));
        var tracker = tracker(List.of(corp), Set.of(ALEX, SAM), events);
        tracker.startYear(Year.of(2026), () -> soFar());
        tracker.endYear(Year.of(2026));
        tracker.startYear(Year.of(2027), () -> soFar());
        tracker.endYear(Year.of(2027));
        tracker.startYear(Year.of(2028), () -> soFar());

        // After Alex's 2027 death, Sam holds both slots ($600k frozen total, averaged ACB $180k, PUC $150k).
        // Redeeming $200k returns 1/3 PUC ($50k), deemed dividend $150k, and averages 1/3 of $180k = $60k ACB.
        // Raw loss = -$10k; affiliated with HoldCo so s. 40(3.6) denies loss and adds $10k back across remaining slots.
        RedemptionSplit split = paid(tracker, SAM, Money.of(200_000), LocalDate.parse("2028-06-01"));
        assertThat(split.paidUpCapitalReturned()).isEqualTo(Money.of(50_000));
        assertThat(split.deemedDividend()).isEqualTo(Money.of(150_000));
        assertThat(split.shareGainOrLoss()).isEqualTo(Money.ZERO);

        tracker.endYear(Year.of(2028));
        var recorded = tracker.snapshots().get(HOLDCO).get(Year.of(2028));
        Money totalAcbRemoved = Money.sum(recorded.costBaseRemoved().values());
        // $180k initial combined ACB - ($60k removed - $10k bumped back) = $130k remaining => $50k net ACB removed!
        assertThat(totalAcbRemoved).isEqualTo(Money.of(50_000));
    }

    @Test
    void aDeadFreezorsSlotCostsWhatTheSpouseTookItAtFromTheDeath() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 500000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 600000}]
                }
                """);
        var death = LocalDate.parse("2027-06-30");
        var events = LifeEvents.of(List.of(
                birth(ALEX, 1966),
                birth(SAM, 1968),
                birth(KID, 1995),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("1995-06-01"))
                        .build(),
                LifeEvent.Death.builder().personId(ALEX).date(death).build(),
                death(SAM, 2050)));
        // Alex's own redemption of $100,000 of his $500,000 takes 1/5 of his $100,000 cost: $80,000 left at his death.
        // Sam took the $400,000 left at their value, all elected out of the rollover (s. 70(5)(b)).
        var inherited = Shareholders.Inherited.builder()
                .death(death)
                .costs(Map.of(HOLDCO, Map.of(ShareValues.FREEZE, Money.of(400_000))))
                .frozenShares(Map.of(HOLDCO, BigDecimal.valueOf(100)))
                .build();
        for (boolean taken : List.of(false, true)) {
            var tracker = tracker(List.of(corp), Set.of(ALEX, SAM), events, taken ? Map.of(ALEX, inherited) : Map.of());
            tracker.startYear(Year.of(2026), () -> soFar());
            paid(tracker, ALEX, Money.of(100_000), JUN_15);
            tracker.endYear(Year.of(2026));
            tracker.startYear(Year.of(2027), () -> soFar());
            tracker.endYear(Year.of(2027));
            var atDeathsYear = tracker.snapshots().get(HOLDCO).get(Year.of(2027));
            assertThat(atDeathsYear.costBaseLeftAtDeath()).containsExactly(entry(ALEX, Money.of(80_000)));
            tracker.startYear(Year.of(2028), () -> soFar());

            // Sam redeems half of what's left: $200,000, of which s. 84(3) deems $160,000 a dividend (the paid-up
            // capital left, $80,000, half of it returned), the proceeds $40,000 (s. 54 "proceeds of disposition" (j)).
            var split = paid(tracker, SAM, Money.of(200_000), LocalDate.parse("2028-06-01"));
            assertThat(split.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
            if (taken) {
                // Against half of Sam's $400,000 cost: a $160,000 loss; the costBaseRemoved restarts at the death.
                assertThat(split.redeemed().gainOrLoss()).isEqualTo(Money.of(-160_000));
                assertThat(atDeathsYear.costBaseRemoved()).doesNotContainKey(ALEX);
            } else {
                // Against half of Alex's $80,000 left, as entered: nil.
                assertThat(split.redeemed().gainOrLoss()).isEqualTo(Money.ZERO);
                assertThat(atDeathsYear.costBaseRemoved()).containsEntry(ALEX, Money.of(20_000));
            }
        }
    }

    @Test
    void anEarlierEstatesFrozenSharesRedeemedCloseTheFreezorsSlotAtNil() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 500000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 600000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2026), birth(KID, 1995)));
        var redeemedOn = LocalDate.parse("2027-01-01");
        var shareholders = Shareholders.of(
                List.of(),
                List.of(corp),
                events,
                SharesAtDeaths.builder()
                        .inherited(Map.of())
                        .redeemed(Map.of(HOLDCO, Map.of(ALEX, redeemedOn)))
                        .build());
        var tracker = tracker(List.of(corp), Set.of(ALEX), events, shareholders);
        tracker.startYear(Year.of(2026), () -> soFar());
        tracker.endYear(Year.of(2026));
        assertThat(tracker.snapshots().get(HOLDCO).get(Year.of(2026)).paidUpCapitalRemoved())
                .isEqualTo(Money.ZERO);
        tracker.startYear(Year.of(2027), () -> soFar());
        tracker.endYear(Year.of(2027));

        // The estate's redemption took what was left of Alex's frozen shares, their $100,000 paid-up capital and cost
        // with them: no later payment redeems them again. The class no longer counts them (Shareholders.redeemed), so
        // no paid-up capital is a redemption's to take off it.
        var after = tracker.snapshots().get(HOLDCO).get(Year.of(2027));
        assertThat(after.paidUpCapitalRemoved()).isEqualTo(Money.ZERO);
        assertThat(after.costBaseRemoved()).containsEntry(ALEX, Money.of(100_000));
        assertThat(tracker.quote(HOLDCO, KID, Money.of(10_000), LocalDate.parse("2027-06-01"))
                        .ordinaryDividend())
                .isEqualTo(Money.of(10_000));
    }

    /**
     * Two freezors, Alex 30 and Sam 70 of HoldCo's 100 common shares ($100 of paid-up capital), frozen for $500,000:
     * Alex's estate's $150,000 part redeemed on January 1, 2027 closes his slot, his $30 of paid-up capital with it,
     * which the class's holders left no longer count (Shareholders.redeemed): nothing is removed by a redemption of
     * shares the class still counts, and Sam's redemption of all of his $350,000 returns his $70 (s. 84(3)), not $40.
     */
    @Test
    void aClosedFreezorsPaidUpCapitalIsTakenOffOnce() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
                  "shareholders": [
                    {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 30, "adjustedCostBase": 30}]},
                    {"holderId": "p2", "holdings": [{"shareClassId": "common", "shares": 70, "adjustedCostBase": 70}]}
                  ],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 500000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 600000}]
                }
                """);
        var events = LifeEvents.of(
                List.of(birth(ALEX, 1966), death(ALEX, 2026), birth(SAM, 1968), death(SAM, 2050), birth(KID, 1995)));
        var shareholders = Shareholders.of(
                List.of(),
                List.of(corp),
                events,
                SharesAtDeaths.builder()
                        .inherited(Map.of())
                        .redeemed(Map.of(HOLDCO, Map.of(ALEX, LocalDate.parse("2027-01-01"))))
                        .build());
        var tracker = tracker(List.of(corp), Set.of(ALEX, SAM), events, shareholders);
        tracker.startYear(Year.of(2026), () -> soFar());
        tracker.endYear(Year.of(2026));
        tracker.startYear(Year.of(2027), () -> soFar());

        var split = paid(tracker, SAM, Money.of(350_000), LocalDate.parse("2027-06-01"));
        tracker.endYear(Year.of(2027));

        assertThat(split.paidUpCapitalReturned()).isEqualTo(Money.of(70));
        assertThat(tracker.snapshots().get(HOLDCO).get(Year.of(2027)).paidUpCapitalRemoved())
                .isEqualTo(Money.of(70));
    }

    @Test
    void computesExactMaxCashForDividendCapWithNonNominalPuc() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 200000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 200000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 500000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 600000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        // Deemed dividend is 60% of cash within room; to cap dividend at $60,000, cash can reach $100,000.
        Money maxCash = tracker.maxCashForDividend(HOLDCO, Set.of(ALEX), Money.of(60_000), Money.of(300_000), JUN_15);
        assertThat(maxCash).isEqualTo(Money.of(100_000));
        assertThat(tracker.quote(HOLDCO, ALEX, maxCash, JUN_15).totalDividend()).isLessThanOrEqualTo(Money.of(60_000));
    }

    @Test
    void allowsPartialLossWhenAdultChildTakesVotingControlSoParentIsNoLongerAffiliated() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 250000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "kid", "shares": 100, "adjustedCostBase": 100}],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(birth(ALEX, 1966), death(ALEX, 2050), birth(KID, 1995)));
        var tracker = tracker(List.of(corp), Set.of(ALEX), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        // Redeem 20% ($20,000 cash): Alex drops from 100 to 80 voting shares while adult child Kid holds 100 voting
        // shares, giving Kid de jure control. Parent and adult child are related but NOT affiliated under s. 251.1,
        // so HoldCo is unaffiliated with Alex immediately after and the -$10,000 loss ($20k PUC proceeds - $30k ACB)
        // is recognized immediately.
        RedemptionSplit split = paid(tracker, ALEX, Money.of(20_000), JAN_15);
        assertThat(split.paidUpCapitalReturned()).isEqualTo(Money.of(20_000));
        assertThat(split.statedCapitalRemoved()).isEqualTo(Money.of(50_000));
        assertThat(split.deemedDividend()).isEqualTo(Money.ZERO);
        assertThat(split.shareGainOrLoss()).isEqualTo(Money.of(-10_000));
    }

    @Test
    void deniesPartialLossWhenSpouseControlsCorporationAfterRedemptionUnderSection251Sub1() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 250000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "p2", "shares": 100, "adjustedCostBase": 100}],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(
                birth(ALEX, 1966),
                death(ALEX, 2050),
                birth(SAM, 1968),
                death(SAM, 2050),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("1995-06-01"))
                        .build()));
        var tracker = tracker(List.of(corp), Set.of(ALEX, SAM), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        // Redeem 20% ($20,000 cash): spouse Sam holds 100 voting shares vs Alex's 80 -> Sam controls HoldCo, so under
        // s. 251.1(1)(b)(iii) HoldCo is affiliated with Alex and s. 40(3.6)(a) denies the -$10,000 loss.
        RedemptionSplit partial = paid(tracker, ALEX, Money.of(20_000), JAN_15);
        assertThat(partial.paidUpCapitalReturned()).isEqualTo(Money.of(20_000));
        assertThat(partial.shareGainOrLoss()).isEqualTo(Money.ZERO);

        tracker.endYear(Year.of(2026));
        var recorded = tracker.snapshots().get(HOLDCO).get(Year.of(2026));
        // Initial ACB $150k - $30k redeemed + $10k bumped back to FROZEN => net removed = $20k.
        assertThat(recorded.costBaseRemoved()).containsEntry(ALEX, Money.of(20_000));
    }

    @Test
    void testsSpousalAffiliationAsOfRedemptionDayRatherThanWholeYear() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 250000}],
                  "shareholders": [{
                    "holderId": "p1",
                    "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 150000}]
                  }],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "shareholders": [{"holderId": "p2", "shares": 100, "adjustedCostBase": 100}],
                    "value": 100000
                  },
                  "accounts": [{"id": "cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}]
                }
                """);
        var events = LifeEvents.of(List.of(
                birth(ALEX, 1966),
                death(ALEX, 2050),
                birth(SAM, 1968),
                death(SAM, 2050),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2026-06-01"))
                        .build()));
        var tracker = tracker(List.of(corp), Set.of(ALEX, SAM), events);
        tracker.startYear(Year.of(2026), () -> soFar());

        // On Jan 15 (before the June 1 union), Sam controls HoldCo (100 vs Alex's 80 voting shares) and is not yet
        // Alex's spouse, so HoldCo is unaffiliated on Jan 15 and the -$10,000 loss is allowed under s. 40(3.6).
        RedemptionSplit beforeMarriage = paid(tracker, ALEX, Money.of(20_000), JAN_15);
        assertThat(beforeMarriage.shareGainOrLoss()).isEqualTo(Money.of(-10_000));

        // On June 15 (after the June 1 union), Sam is Alex's spouse and controls HoldCo (100 vs 60 voting shares), so
        // HoldCo IS affiliated on June 15 and s. 40(3.6)(a) denies the second -$10,000 loss.
        RedemptionSplit afterMarriage = paid(tracker, ALEX, Money.of(20_000), JUN_15);
        assertThat(afterMarriage.shareGainOrLoss()).isEqualTo(Money.ZERO);
    }

    /** A redemption paid, its dividend typed non-eligible: no capital dividend for s. 112(3)(a) to read. */
    private static RedemptionSplit paid(
            FreezeRedemptionTracker tracker, PersonId recipient, Money cash, LocalDate day) {
        var split = tracker.redeem(HOLDCO, recipient, cash, day);
        return tracker.typed(
                HOLDCO, recipient, split, Dividends.of(DividendType.NON_ELIGIBLE, split.totalDividend()), true);
    }

    private FreezeRedemptionTracker tracker(
            List<Corporation> corporations, Set<PersonId> taxpayers, LifeEvents events) {
        return tracker(corporations, taxpayers, events, Map.of());
    }

    private FreezeRedemptionTracker tracker(
            List<Corporation> corporations,
            Set<PersonId> taxpayers,
            LifeEvents events,
            Map<PersonId, Shareholders.Inherited> inherited) {
        return tracker(
                corporations,
                taxpayers,
                events,
                Shareholders.of(List.of(), corporations, events, SharesAtDeaths.inheritedOnly(inherited)));
    }

    private FreezeRedemptionTracker tracker(
            List<Corporation> corporations, Set<PersonId> taxpayers, LifeEvents events, Shareholders shareholders) {
        var market = market();
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(associationCalculator)
                .corporations(corporations)
                .events(events)
                .individuals(taxpayers.stream().toList())
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());
        return new FreezeRedemptionTracker(
                corporateTaxCalculator,
                corporations,
                taxpayers,
                events,
                market,
                LawChanges.NONE,
                shareholders,
                associations,
                Year.of(2026).atDay(1),
                CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                        .file()
                        .getSmallHoldingThreshold());
    }

    private static CorporateAttributions.SoFar soFar() {
        var windUpLosses = new WindUpLosses() {
            @Override
            public List<CorporateTaxRequest> precedingYears(Year windUpYear) {
                return List.of();
            }

            @Override
            public List<CorporationsYear> runTo(LocalDate windUpDay, List<CorporateFlow.Scheduled> flows) {
                return List.of();
            }
        };
        return CorporateAttributions.SoFar.builder()
                .corporations(List.of())
                .paidByCorporations(_ -> Map.of())
                .windUpLosses(windUpLosses)
                .freezeRedemptions(Map.of())
                .build();
    }

    private static Market market() {
        return Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                Year.of(2026));
    }

    private static Corporation corporation(String json) {
        Corporation raw = Json.mapper().readValue(json, Corporation.class);
        var holders = raw.getShareholders().stream()
                .map(s -> s.withHolderId(PersonId.of(s.getHolderId().value())))
                .toList();
        var freeze = raw.findFreeze()
                .map(f -> f.toBuilder()
                        .shareholders(f.getShareholders().stream()
                                .map(ns -> ns.withHolderId(
                                        PersonId.of(ns.getHolderId().value())))
                                .toList())
                        .build())
                .orElse(null);
        return raw.toBuilder().shareholders(holders).freeze(freeze).build();
    }

    private static LifeEvent birth(PersonId id, int birthYear) {
        return LifeEvent.Birth.builder()
                .personId(id)
                .parents(List.of())
                .date(LocalDate.of(birthYear, 1, 1))
                .build();
    }

    private static LifeEvent death(PersonId id, int deathYear) {
        return LifeEvent.Death.builder()
                .personId(id)
                .date(LocalDate.of(deathYear, 12, 31))
                .build();
    }
}
