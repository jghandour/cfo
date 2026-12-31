package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Whether a parent its subsidiary's wind-up lists by class, no payout share given, is connected with it (s. 186(4)): by
 * the shares the listing gives, each class's own, not one voting class held at its part of the payout.
 */
class ListedConnectionTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    /**
     * HoldCo holds all 100 common shares, the right to the remaining property; Sam holds 1,000 preferred shares
     * redeemable for $900. A $2,000 payout pays the preferred $900 and the common $1,100: HoldCo's shares are worth
     * 55% of the shares' value, but carry 100 of the 1,100 votes, every class voting where the wind-up's classes say
     * nothing of voting rights: 9.1%, not more than 10% (s. 186(4)(b)), and no control (s. 186(2)), so not connected.
     * The one class at its part of the payout read 55% of the votes, and connected.
     */
    @Test
    void theListingsVotesAreItsSharesOfEachClass() {
        var subsidiary =
                Subsidiary.builder().corporationId(CorporationId.of("opco")).build();

        assertThat(subsidiary.connectedWith(parent(), windUp(), Money.of("2000")))
                .isFalse();
    }

    /**
     * The same, the subsidiary's shareholdings given with the preferred shares not voting: HoldCo's 100 common shares
     * are every vote, so it controls the subsidiary (s. 186(2)) and is connected; the given shares take the listing's
     * place.
     */
    @Test
    void sharesGivenSayWhichClassesVote() {
        var subsidiary = Subsidiary.builder()
                .corporationId(CorporationId.of("opco"))
                .shareholdings(Json.mapper().readValue("""
                        {
                          "corporationId": "opco",
                          "shareClasses": [
                            {"id": "preferred", "voting": false, "issuedShares": 1000, "fairMarketValuePerShare": 0.9},
                            {"id": "common", "voting": true, "common": true, "issuedShares": 100,
                             "fairMarketValuePerShare": 11}
                          ],
                          "shareholders": [
                            {"holderId": "sam", "shareClassId": "preferred", "shares": 1000},
                            {"holderId": "holdco", "shareClassId": "common", "shares": 100}
                          ]
                        }
                        """, Shareholdings.class))
                .build();

        assertThat(subsidiary.connectedWith(parent(), windUp(), Money.of("2000")))
                .isTrue();
    }

    private static CorporateTaxYear parent() {
        return Json.mapper().readValue("""
                {"id": "holdco", "name": "HoldCo"}
                """, CorporateTaxYear.class);
    }

    private static WindUpYear windUp() {
        return Json.mapper().readValue("""
                {
                  "shareClasses": [
                    {"id": "preferred", "issuedShares": 1000, "redemptionValue": 900, "remainingProperty": false},
                    {"id": "common", "issuedShares": 100, "remainingProperty": true}
                  ],
                  "shareholders": [
                    {"corporationId": "%s", "holdings": [{"shareClassId": "common", "shares": 100}]}
                  ],
                  "otherShareholders": [
                    {"holderId": "sam", "kind": "INDIVIDUAL", "holdings": [{"shareClassId": "preferred", "shares": 1000}]}
                  ]
                }
                """.formatted(HOLDCO.value()), WindUpYear.class);
    }
}
