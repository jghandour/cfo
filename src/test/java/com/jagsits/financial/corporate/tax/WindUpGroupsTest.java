package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A subsidiary wound up into its parent (s. 88(1)): the route given, or the one paying the parent's holders more. */
class WindUpGroupsTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    private static final String HOLDCO_YEAR = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "windUp": {
                "cash": 1000,
                "shareClasses": [{"id": "common", "paidUpCapital": 100}],
                "shareholders": [],
                "otherShareholders": [
                  {"holderId": "alex", "kind": "INDIVIDUAL", "holdings": [{"shareClassId": "common", "shares": 100}]}
                ],
                "subsidiaries": [{"corporationId": "opco"}]
              }
            }
            """;

    private static final String OPCO_YEAR = """
            {
              "id": "opco",
              "name": "OpCo",
              "windUp": {
                "cash": 5000,
                "investments": 100000,
                "investmentsCostBase": 40000,
                "shareClasses": [{"id": "common", "paidUpCapital": 100}],
                "shareholders": [
                  {"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                ]
              }
            }
            """;

    private static WindUpGroups groups(Map<CorporationId, Boolean> routes) {
        var years = Map.of(
                HOLDCO, Json.mapper().readValue(HOLDCO_YEAR, CorporateTaxYear.class),
                OPCO, Json.mapper().readValue(OPCO_YEAR, CorporateTaxYear.class));
        var calculator = SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class);
        return new WindUpGroups(
                calculator,
                Year.of(2026),
                LawChanges.NONE,
                List.of(HOLDCO, OPCO),
                years::get,
                List::of,
                group -> List.copyOf(group),
                routes,
                false);
    }

    private static Rate payoutShare(WindUpGroups groups) {
        return groups.routed(HOLDCO)
                .get(HOLDCO)
                .getWindUp()
                .getSubsidiaries()
                .getFirst()
                .getPayoutShare();
    }

    @Test
    void aSubsidiaryDistributingItsPropertyIsAllItsParents() {
        var groups = groups(Map.of(OPCO, true));
        assertThat(groups.distributable()).containsExactly(OPCO);
        assertThat(groups.distributes(OPCO)).isTrue();
        assertThat(payoutShare(groups)).isEqualTo(Rate.ONE);
        assertThat(groups.routed(HOLDCO)
                        .get(HOLDCO)
                        .getWindUp()
                        .getSubsidiaries()
                        .getFirst()
                        .isPropertyDistributed())
                .isTrue();
    }

    @Test
    void aSubsidiaryPayingOutBeforeItsWindingUpPaysItsParentItsPart() {
        var groups = groups(Map.of(OPCO, false));
        assertThat(groups.distributes(OPCO)).isFalse();
        // Listing its parent by class, the subsidiary's classes give its part: no payout share is written.
        assertThat(groups.routed(HOLDCO)
                        .get(HOLDCO)
                        .getWindUp()
                        .getSubsidiaries()
                        .getFirst()
                        .findPayoutShare())
                .isEmpty();
        assertThat(groups.windUp(OPCO).fundsDistributed().isPositive()).isTrue();
    }

    @Test
    void aRouteNotGivenIsTheOnePayingTheParentsHoldersMore() {
        var inKind = groups(Map.of(OPCO, true)).windUp(HOLDCO).fundsDistributed();
        var sold = groups(Map.of(OPCO, false)).windUp(HOLDCO).fundsDistributed();
        var chosen = groups(Map.of());
        assertThat(chosen.windUp(HOLDCO).fundsDistributed()).isEqualTo(inKind.isGreaterThan(sold) ? inKind : sold);
        assertThat(chosen.distributes(OPCO)).isEqualTo(inKind.isGreaterThan(sold));
    }

    private static final String TWO_SUBSIDIARIES_HOLDCO = HOLDCO_YEAR.replace(
            "\"subsidiaries\": [{\"corporationId\": \"opco\"}]",
            "\"subsidiaries\": [{\"corporationId\": \"lossco\"}, {\"corporationId\": \"gainco\"}]");

    private static String subsidiary(String id, int investments, int costBase) {
        return OPCO_YEAR
                .replace("\"opco\"", "\"" + id + "\"")
                .replace("\"OpCo\"", "\"" + id + "\"")
                .replace("\"cash\": 5000", "\"cash\": 0")
                .replace("\"investments\": 100000", "\"investments\": " + investments)
                .replace("\"investmentsCostBase\": 40000", "\"investmentsCostBase\": " + costBase);
    }

    private static final CorporationId LOSSCO = CorporationId.of("lossco");
    private static final CorporationId GAINCO = CorporationId.of("gainco");

    private static WindUpGroups twoSubsidiaries(Map<CorporationId, Boolean> routes) {
        return twoSubsidiaries(routes, subsidiary("lossco", 50_000, 100_000));
    }

    private static WindUpGroups twoSubsidiaries(Map<CorporationId, Boolean> routes, String lossco) {
        var years = Map.of(
                HOLDCO, Json.mapper().readValue(TWO_SUBSIDIARIES_HOLDCO, CorporateTaxYear.class),
                LOSSCO, Json.mapper().readValue(lossco, CorporateTaxYear.class),
                GAINCO, Json.mapper().readValue(subsidiary("gainco", 200_000, 100_000), CorporateTaxYear.class));
        return new WindUpGroups(
                SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class),
                Year.of(2026),
                LawChanges.NONE,
                List.of(HOLDCO, LOSSCO, GAINCO),
                years::get,
                List::of,
                group -> List.copyOf(group),
                routes,
                false);
    }

    /**
     * Two subsidiaries wound up into HoldCo (s. 88(1)), every share its at a cost of its $100 paid-up capital (no gain on them): LossCo's investments worth $50,000 at a cost
     * of $100,000, GainCo's $200,000 at $100,000. Worked from the law before the engine ran: distributed in kind, each
     * passes its property at its cost (s. 88(1)(a), (c)), so HoldCo sells $250,000 of property costing $200,000 on its
     * own winding-up, LossCo's loss netting GainCo's gain (s. 3(b), 39(1)): a taxable capital gain of $25,000, taxed at
     * 50.17% (38% less the 10% abatement, the 10 2/3% additional refundable tax, Ontario's 11.5%) with 30 2/3% of it
     * refunded on its wind-up dividend (s. 129(4)), $4,875 net. Either kept out of kind, the loss is LossCo's or
     * HoldCo's with no gain beside it, and GainCo's $50,000 taxable gain bears $9,750 net, at GainCo or at HoldCo
     * (GainCo's refund on its dividend to HoldCo paid back as Part IV tax, s. 186(1)(b), and refunded on HoldCo's). So
     * each way weighed alone, LossCo first with GainCo out of kind, gains nothing in kind and stays out (a tie goes not
     * in kind), and GainCo then gains nothing in kind either: the greedy order pays Alex $4,875 less than the
     * combination, both in kind, that the search finds.
     */
    @Test
    void twoSubsidiariesTakeTheCombinationOfWaysPayingTheParentsHoldersTheMost() {
        var chosen = twoSubsidiaries(Map.of());
        var both = twoSubsidiaries(Map.of(LOSSCO, true, GAINCO, true))
                .windUp(HOLDCO)
                .fundsDistributed();
        var neither = twoSubsidiaries(Map.of(LOSSCO, false, GAINCO, false))
                .windUp(HOLDCO)
                .fundsDistributed();
        assertThat(chosen.distributes(LOSSCO)).isTrue();
        assertThat(chosen.distributes(GAINCO)).isTrue();
        assertThat(chosen.windUp(HOLDCO).fundsDistributed()).isEqualTo(both);
        assertThat(both.minus(neither)).isEqualTo(Money.of("4875"));
        for (var lossInKind : List.of(true, false)) {
            assertThat(twoSubsidiaries(Map.of(LOSSCO, lossInKind, GAINCO, !lossInKind))
                            .windUp(HOLDCO)
                            .fundsDistributed())
                    .isEqualTo(neither);
        }
    }

    /**
     * LossCo's route listed (paid out before its winding-up, not in kind) and GainCo's open, LossCo designating $60,000
     * eligible on its wind-up: it sells its $50,000 of investments at a loss, so it pays out $50,000, $49,900 of it a
     * deemed dividend past its $100 of paid-up capital (s. 84(2)), and the designation passes it (s. 89(14) designates
     * a taxable dividend paid, so at most what the deemed dividend leaves past the capital dividend). GainCo's ways
     * tried don't reach LossCo's payout (a subsidiary's doesn't depend on its parent), so its route is the one filed
     * and its designation is refused, not paid as far as its dividend goes; with LossCo's own way tried, the same
     * designation is paid at most the dividend of each way tried.
     */
    @Test
    void aRouteListedBesideAnOpenOneIsRefusedASplitPastItsDeemedDividend() {
        var designated = subsidiary("lossco", 50_000, 100_000)
                .replace("\"cash\": 0,", "\"cash\": 0, \"eligibleDividendDesignated\": 60000,");
        assertThatThrownBy(
                        () -> twoSubsidiaries(Map.of(LOSSCO, false), designated).windUp(HOLDCO))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("windUp.eligibleDividendDesignated")
                .hasMessageContaining("must be at most the deemed dividend less the capital dividend");
        assertThat(twoSubsidiaries(Map.of(), designated)
                        .windUp(HOLDCO)
                        .fundsDistributed()
                        .isPositive())
                .isTrue();
    }

    private static final CorporationId MIDCO = CorporationId.of("midco");

    private static String year(String id, String holder, int investments, int costBase, String subsidiaries) {
        return """
                {
                  "id": "%s",
                  "name": "%s",
                  "windUp": {
                    "cash": 0,
                    "investments": %d,
                    "investmentsCostBase": %d,
                    "shareClasses": [{"id": "common", "paidUpCapital": 100}],
                    "shareholders": [
                      {"corporationId": "%s", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                    ],
                    "subsidiaries": [%s]
                  }
                }
                """.formatted(id, id, investments, costBase, holder, subsidiaries);
    }

    private static WindUpGroups chain(Map<CorporationId, Boolean> routes) {
        return chain(
                routes,
                year("midco", "holdco", 0, 0, "{\"corporationId\": \"lossco\"}"),
                year("lossco", "midco", 50_000, 100_000, ""));
    }

    private static WindUpGroups chain(Map<CorporationId, Boolean> routes, String midco, String lossco) {
        var holdco = HOLDCO_YEAR
                .replace("\"cash\": 1000", "\"cash\": 0, \"investments\": 200000, \"investmentsCostBase\": 100000")
                .replace("\"corporationId\": \"opco\"", "\"corporationId\": \"midco\"");
        var years = Map.of(
                HOLDCO,
                Json.mapper().readValue(holdco, CorporateTaxYear.class),
                MIDCO,
                Json.mapper().readValue(midco, CorporateTaxYear.class),
                LOSSCO,
                Json.mapper().readValue(lossco, CorporateTaxYear.class));
        return new WindUpGroups(
                SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class),
                Year.of(2026),
                LawChanges.NONE,
                List.of(HOLDCO, MIDCO, LOSSCO),
                years::get,
                List::of,
                group -> List.copyOf(group),
                routes,
                false);
    }

    /**
     * A chain wound up under s. 88(1), every share the parent's: LossCo into MidCo, MidCo (nothing of its own) into
     * HoldCo, whose own investments are worth $200,000 at a cost of $100,000; LossCo's are worth $50,000 at $100,000.
     * Worked from the law before the engine ran: both distributed in kind, LossCo's property passes to MidCo at its
     * cost and MidCo's to HoldCo at its cost to MidCo (s. 88(1)(a), (c)), so HoldCo sells $250,000 of property costing
     * $200,000 on its own winding-up, the loss netting its gain (s. 3(b), 39(1)): a taxable capital gain of $25,000,
     * $4,875 net (as above). Either kept out of kind, the loss is LossCo's or MidCo's with no gain beside it, and
     * HoldCo's own $50,000 taxable gain bears $9,750 net. MidCo's wind-up settled first by what it pays HoldCo finds
     * LossCo's ways equal ($50,000 either way, the loss lost) and keeps it out of kind (a tie goes not in kind), and
     * MidCo's way then makes no difference to HoldCo: settling the lower level first pays Alex $4,875 less than the
     * chain searched as one, both in kind.
     */
    @Test
    void aChainTakesTheCombinationOfWaysPayingTheTopParentsHoldersTheMost() {
        var chosen = chain(Map.of());
        var both = chain(Map.of(LOSSCO, true, MIDCO, true)).windUp(HOLDCO).fundsDistributed();
        var neither = chain(Map.of(LOSSCO, false, MIDCO, false)).windUp(HOLDCO).fundsDistributed();
        assertThat(chosen.distributes(LOSSCO)).isTrue();
        assertThat(chosen.distributes(MIDCO)).isTrue();
        assertThat(chosen.windUp(HOLDCO).fundsDistributed()).isEqualTo(both);
        assertThat(both.minus(neither)).isEqualTo(Money.of("4875"));
        for (var lossInKind : List.of(true, false)) {
            assertThat(chain(Map.of(LOSSCO, lossInKind, MIDCO, !lossInKind))
                            .windUp(HOLDCO)
                            .fundsDistributed())
                    .isEqualTo(neither);
        }
        assertThat(chain(Map.of(LOSSCO, true, MIDCO, false)).windUp(MIDCO).fundsDistributed())
                .isEqualTo(
                        chain(Map.of(LOSSCO, false, MIDCO, false)).windUp(MIDCO).fundsDistributed())
                .isEqualTo(Money.of("50000"));
    }

    private static String designating(String year) {
        return year.replace("\"cash\": 0,", "\"cash\": 0, \"eligibleDividendDesignated\": 60000,");
    }

    /**
     * MidCo's route listed (paid out before its winding-up) and LossCo's open, MidCo designating $60,000 eligible on
     * its wind-up, past the $49,900 deemed dividend of LossCo's $50,000 paid on to HoldCo at most (s. 84(2), 89(14)):
     * LossCo's ways tried reach MidCo, the parent it winds up into, so MidCo's payout differs with them and its
     * designation is paid at most the deemed dividend of each way tried, not refused; with LossCo's route listed too,
     * nothing is tried and it's refused.
     */
    @Test
    void aListedParentOfAnOpenSubsidiaryIsPaidASplitAtMostItsDeemedDividend() {
        var midco = designating(year("midco", "holdco", 0, 0, "{\"corporationId\": \"lossco\"}"));
        var lossco = year("lossco", "midco", 50_000, 100_000, "");
        var groups = chain(Map.of(MIDCO, false), midco, lossco);
        assertThat(groups.windUp(HOLDCO).fundsDistributed().isPositive()).isTrue();
        var paid = groups.windUp(MIDCO);
        var deemed = paid.fundsDistributed().minus(paid.paidUpCapitalReturned());
        assertThat(deemed.isPositive()).isTrue();
        assertThat(paid.eligibleDividend()).isEqualTo(deemed.minus(paid.capitalDividend()));
        assertThat(paid.nonEligibleDividend()).isEqualTo(Money.ZERO);
        assertThatThrownBy(() -> chain(Map.of(MIDCO, false, LOSSCO, false), midco, lossco)
                        .windUp(HOLDCO))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("windUp.eligibleDividendDesignated");
    }

    /**
     * LossCo's route listed and MidCo's open, LossCo designating $60,000 eligible past its $49,900 deemed dividend:
     * MidCo's ways tried don't reach LossCo below it (a subsidiary's payout doesn't depend on its parent's way), so
     * LossCo's route is the one filed and its designation refused.
     */
    @Test
    void aListedSubsidiaryUnderAnOpenOneIsRefusedASplitPastItsDeemedDividend() {
        var midco = year("midco", "holdco", 0, 0, "{\"corporationId\": \"lossco\"}");
        var lossco = designating(year("lossco", "midco", 50_000, 100_000, ""));
        assertThatThrownBy(() -> chain(Map.of(LOSSCO, false), midco, lossco).windUp(HOLDCO))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("windUp.eligibleDividendDesignated")
                .hasMessageContaining("must be at most the deemed dividend less the capital dividend");
    }

    @Test
    void aSubsidiaryTheParentDoesNotHoldEverySharesOfIsNotDistributable() {
        var years = Map.of(
                HOLDCO,
                Json.mapper().readValue(HOLDCO_YEAR, CorporateTaxYear.class),
                OPCO,
                Json.mapper()
                        .readValue(
                                OPCO_YEAR.replace(
                                        "\"shareholders\": [",
                                        "\"otherShareholders\": [{\"holderId\": \"sam\", \"kind\": \"INDIVIDUAL\","
                                                + " \"holdings\": [{\"shareClassId\": \"common\", \"shares\": 5}]}],"
                                                + " \"shareholders\": ["),
                                CorporateTaxYear.class));
        var groups = new WindUpGroups(
                SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class),
                Year.of(2026),
                LawChanges.NONE,
                List.of(HOLDCO, OPCO),
                years::get,
                List::of,
                group -> List.copyOf(group),
                Map.of(),
                false);
        assertThat(groups.distributable()).isEmpty();
    }

    /** Its wind-up giving no share classes, the subsidiary's payout share is the request's. */
    @Test
    void aCorporateTaxRequestRefusesASubsidiaryWithoutItsPayoutShare() {
        var unlisted = OPCO_YEAR.substring(0, OPCO_YEAR.indexOf(",\n    \"shareClasses\"")) + "\n  }\n}\n";
        var request = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": [" + HOLDCO_YEAR + "," + unlisted + "]}",
                        CorporateTaxRequest.class);
        var normalizer = SpecificationContextEngine.context().getBean(CorporateTaxNormalizer.class);
        assertThatThrownBy(() -> normalizer.normalize(request))
                .hasMessageContaining("corporations[0].windUp.subsidiaries[0].payoutShare");
    }

    /**
     * Review SHOULD 4: its wind-up listing the parent by class, paid out, the parent's part is its classes' (one fact in
     * one place), so the entry gives no payout share: the request is filed without one, and refused with one.
     */
    @Test
    void aSubsidiaryListingItsParentByClassTakesNoPayoutShare() {
        var normalizer = SpecificationContextEngine.context().getBean(CorporateTaxNormalizer.class);
        var request = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": [" + HOLDCO_YEAR + "," + OPCO_YEAR + "]}",
                        CorporateTaxRequest.class);
        assertThatCode(() -> normalizer.normalize(request)).doesNotThrowAnyException();
        var given = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": ["
                                + HOLDCO_YEAR.replace(
                                        "{\"corporationId\": \"opco\"}",
                                        "{\"corporationId\": \"opco\", \"payoutShare\": 1}")
                                + "," + OPCO_YEAR + "]}",
                        CorporateTaxRequest.class);
        var calculator = SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class);
        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(given)))
                .hasMessageContaining("corporations[0].windUp.subsidiaries[0].payoutShare");
    }

    /**
     * Exact half-cent check: OpCo has $2,999,994.06 paid-up capital and $6,000,000 cash ($3,000,005.94 excess, past
     * $2,000,000 so the 16-digit cut survives 10 decimal places), and HoldCo holds 1/12 of its shares ({@code shares:
     * 1, issuedShares: 12}). HoldCo's exact deemed dividend is $3,000,005.94 × 1/12 = $250,000.495 → $250,000.50
     * ($250,001 on T2 line 320), whereas a 16-digit {@code payoutShare} of 0.0833333333333333 cuts under half a cent
     * to $250,000.49 ($250,000 on T2 line 320).
     */
    @Test
    void anExactOneTwelfthSubsidiaryShareRoundsHalfCentDividendUp() {
        var opco = """
                {
                  "id": "opco",
                  "name": "OpCo",
                  "windUp": {
                    "cash": 6000000,
                    "paidUpCapital": 2999994.06
                  }
                }
                """;
        var exactHoldco = """
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "windUp": {
                    "cash": 0,
                    "subsidiaries": [{
                      "corporationId": "opco",
                      "shares": 1,
                      "issuedShares": 12
                    }]
                  }
                }
                """;
        var rateHoldco = """
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "windUp": {
                    "cash": 0,
                    "subsidiaries": [{
                      "corporationId": "opco",
                      "payoutShare": 0.0833333333333333
                    }]
                  }
                }
                """;
        var normalizer = SpecificationContextEngine.context().getBean(CorporateTaxNormalizer.class);
        var calculator = SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class);
        var exactRequest = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": [" + exactHoldco + "," + opco + "]}",
                        CorporateTaxRequest.class);
        var rateRequest = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": [" + rateHoldco + "," + opco + "]}",
                        CorporateTaxRequest.class);
        var exactResponse = calculator.calculate(normalizer.normalize(exactRequest));
        var rateResponse = calculator.calculate(normalizer.normalize(rateRequest));
        assertThat(exactResponse.corporations().get(HOLDCO).taxableDividendsDeductible())
                .isEqualTo(Money.of(250_001));
        assertThat(rateResponse.corporations().get(HOLDCO).taxableDividendsDeductible())
                .isEqualTo(Money.of(250_000));
    }

    @Test
    void subsidiaryShareRatioValidation() {
        var unlisted = OPCO_YEAR.substring(0, OPCO_YEAR.indexOf(",\n    \"shareClasses\"")) + "\n  }\n}\n";
        var normalizer = SpecificationContextEngine.context().getBean(CorporateTaxNormalizer.class);
        var both = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": ["
                                + HOLDCO_YEAR.replace(
                                        "{\"corporationId\": \"opco\"}",
                                        "{\"corporationId\": \"opco\", \"payoutShare\": 0.5, \"shares\": 1, \"issuedShares\": 2}")
                                + "," + unlisted + "]}",
                        CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(both))
                .hasMessageContaining("corporations[0].windUp.subsidiaries[0].shares")
                .hasMessageContaining("cannot be given beside payoutShare");
        var halfGiven = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": ["
                                + HOLDCO_YEAR.replace(
                                        "{\"corporationId\": \"opco\"}", "{\"corporationId\": \"opco\", \"shares\": 1}")
                                + "," + unlisted + "]}",
                        CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(halfGiven))
                .hasMessageContaining("corporations[0].windUp.subsidiaries[0].issuedShares")
                .hasMessageContaining("must be given with shares");
        var overIssued = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": ["
                                + HOLDCO_YEAR.replace(
                                        "{\"corporationId\": \"opco\"}",
                                        "{\"corporationId\": \"opco\", \"shares\": 3, \"issuedShares\": 2}")
                                + "," + unlisted + "]}",
                        CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(overIssued))
                .hasMessageContaining("corporations[0].windUp.subsidiaries[0].shares")
                .hasMessageContaining("must not exceed issuedShares");
        var zeroIssued = Json.mapper()
                .readValue(
                        "{\"year\": 2026, \"corporations\": ["
                                + HOLDCO_YEAR.replace(
                                        "{\"corporationId\": \"opco\"}",
                                        "{\"corporationId\": \"opco\", \"propertyDistributed\": true, \"shares\": 1, \"issuedShares\": 0}")
                                + "," + unlisted + "]}",
                        CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(zeroIssued))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].windUp.subsidiaries[0].issuedShares");
    }
}
