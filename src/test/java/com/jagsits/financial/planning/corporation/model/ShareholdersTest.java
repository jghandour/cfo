package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ShareholdersTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final LocalDate DEATH = LocalDate.parse("2027-12-31");

    private final Corporation holdco = corporation("""
            {
              "id": "holdco",
              "name": "HoldCo",
              "shareClasses": [
                {"id": "common", "_type": "COMMON"},
                {"id": "pref", "_type": "PREFERRED", "redemptionValue": 1000}
              ],
              "shareholders": [{
                "holderId": "p1",
                "holdings": [
                  {"shareClassId": "common", "shares": 60, "adjustedCostBase": 6000},
                  {"shareClassId": "pref", "shares": 10, "adjustedCostBase": 500},
                  {"shareClassId": "common", "shares": 40, "adjustedCostBase": 2000}
                ]
              }]
            }
            """);

    @Test
    void aFirstDeathsClassCostsTheSpouseItsRecipientCostFromTheYearAfterSharedOverItsHoldingsByCost() {
        var shareholders = shareholders(BigDecimal.ZERO);

        // The heir's from the next year: on the death's year's last day, still as entered.
        assertThat(costs(shareholders.on(holdco, DEATH))).containsExactly(cost(6_000), cost(500), cost(2_000));
        // One pool (s. 47(1)): $100,000 over the two common holdings by their cost, $6,000 : $2,000; the pref, which
        // the death didn't cost again, as entered.
        assertThat(costs(shareholders.on(holdco, LocalDate.parse("2028-01-01"))))
                .containsExactly(cost(75_000), cost(500), cost(25_000));
    }

    @Test
    void theHoldingsAFreezeFrozeKeepTheirCostTheClassesCostSharedOverTheRest() {
        // The freeze froze Alex's first 60 growth shares: the frozen shares' cost is the freeze's (FrozenShares).
        var shareholders = shareholders(BigDecimal.valueOf(60));

        assertThat(costs(shareholders.on(holdco, LocalDate.parse("2028-01-01"))))
                .containsExactly(cost(6_000), cost(500), cost(100_000));
    }

    @Test
    void anEarlierEstatesSharesRedeemedAreNoLongerItsFromTheDayTheClassesPaidUpCapitalLessTheirs() {
        var opco = corporation("""
                {
                  "id": "opco",
                  "name": "OpCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 1000}],
                  "shareholders": [
                    {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 30, "adjustedCostBase": 30}]},
                    {"holderId": "p2", "holdings": [{"shareClassId": "common", "shares": 70, "adjustedCostBase": 70}]}
                  ]
                }
                """);
        var day = LocalDate.parse("2027-01-01");
        var shareholders = Shareholders.AS_ENTERED.toBuilder()
                .redeemed(Map.of(opco.getId(), Map.of(ALEX, day)))
                .build();

        // The day before, still the estate's; from the day, Sam's alone, the class's paid-up capital less the 30
        // shares' $300 (s. 84(3), the shares cancelled).
        assertThat(shareholders.on(opco, day.minusDays(1))).hasSize(2);
        var after = shareholders.on(List.of(opco), day).getFirst();
        assertThat(after.getShareholders())
                .extracting(Corporation.Shareholder::getHolderId)
                .containsExactly(PersonId.of("p2"));
        assertThat(after.getShareClasses().getFirst().getPaidUpCapital()).isEqualTo(Money.of(700));
        assertThat(after.getPaidUpCapitalOf(PersonId.of("p2"))).isEqualTo(Money.of(700));
        assertThat(shareholders.changes(opco)).containsExactly(day);
    }

    @Test
    void holdersWithNoHoldingsEnteredEachHoldOneShareOfTheOneClassForTheRedemption() {
        var opco = corporation("""
                {
                  "id": "opco",
                  "name": "OpCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 1000}],
                  "shareholders": [{"holderId": "p1"}, {"holderId": "p2"}]
                }
                """);
        var day = LocalDate.parse("2027-01-01");
        var shareholders = Shareholders.AS_ENTERED.toBuilder()
                .redeemed(Map.of(opco.getId(), Map.of(ALEX, day)))
                .build();

        // Each holds one share of the one class (IssuedShares.of): Alex's half of the $1,000 cancelled with his.
        var after = shareholders.on(List.of(opco), day).getFirst();
        assertThat(after.getShareClasses().getFirst().getPaidUpCapital()).isEqualTo(Money.of(500));
    }

    private static Shareholders shareholders(BigDecimal frozen) {
        var inherited = Shareholders.Inherited.builder()
                .death(DEATH)
                .costs(Map.of(HOLDCO, Map.of(COMMON, Money.of(100_000))))
                .frozenShares(Map.of(HOLDCO, frozen))
                .build();
        return Shareholders.AS_ENTERED.toBuilder()
                .inherited(Map.of(ALEX, inherited))
                .build();
    }

    private static List<Money> costs(List<Corporation.Shareholder> holders) {
        return holders.stream()
                .flatMap(h -> h.getHoldings().stream())
                .map(Corporation.Holding::getAdjustedCostBase)
                .toList();
    }

    private static Money cost(long dollars) {
        return Money.of(dollars);
    }

    private static Corporation corporation(String json) {
        Corporation raw = Json.mapper().readValue(json, Corporation.class);
        return raw.toBuilder()
                .shareholders(raw.getShareholders().stream()
                        .map(s -> s.withHolderId(PersonId.of(s.getHolderId().value())))
                        .toList())
                .build();
    }
}
