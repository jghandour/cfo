package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.Json;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * T2 Schedule 28 elections (ITA s. 256(2)(b)(ii)) from the request as JSON: the election's default, and where it nils
 * nothing.
 */
class Schedule28ElectionTest implements WithAssertions {

    /**
     * The worked example's three corporations (AssociationWorkedExamplesTest), C Co's election left out or null: no
     * election, so A Co and B Co, each associated with C Co, are associated with each other (s. 256(2)(a)), one group,
     * and no business limit is nil.
     */
    @Test
    void nullAndOmittedSchedule28ElectionDefaultToFalse() {
        var omitted = thirdCorporation("");
        var withNull = thirdCorporation(", \"schedule28Election\": null");

        assertThat(Json.mapper()
                        .readValue(omitted, AssociationRequest.class)
                        .getCorporations()
                        .get(2)
                        .isSchedule28Election())
                .isFalse();
        assertThat(Json.mapper()
                        .readValue(withNull, AssociationRequest.class)
                        .getCorporations()
                        .get(2)
                        .isSchedule28Election())
                .isFalse();

        var omittedResponse = Json.mapper().readTree(calculateJson(omitted));
        var nullResponse = Json.mapper().readTree(calculateJson(withNull));

        assertThat(groupIds(omittedResponse)).containsExactly(List.of("a-co", "b-co", "c-co"));
        assertThat(omittedResponse
                        .path("corporations")
                        .path("c-co")
                        .path("businessLimitNil")
                        .asBoolean())
                .isFalse();
        assertThat(groupIds(nullResponse)).isEqualTo(groupIds(omittedResponse));
        assertThat(nullResponse
                        .path("corporations")
                        .path("c-co")
                        .path("businessLimitNil")
                        .asBoolean())
                .isFalse();
    }

    /** Alex controls A Co and C Co by its votes, Sam B Co and C Co by its value; C Co's election as given. */
    private static String thirdCorporation(String election) {
        return """
                {
                  "year": 2026,
                  "individuals": [{"id": "alex"}, {"id": "sam"}],
                  "corporations": [{"id": "a-co"}, {"id": "b-co"}, {"id": "c-co"%s}],
                  "periods": [{
                    "startDate": "2026-01-01",
                    "corporations": [
                      {
                        "corporationId": "a-co",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 100}],
                        "shareholders": [{"holderId": "alex", "shareClassId": "common", "shares": 100}]
                      },
                      {
                        "corporationId": "b-co",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 100}],
                        "shareholders": [{"holderId": "sam", "shareClassId": "common", "shares": 100}]
                      },
                      {
                        "corporationId": "c-co",
                        "shareClasses": [
                          {"id": "voting", "voting": true, "common": false, "issuedShares": 100, "fairMarketValuePerShare": 1},
                          {"id": "common", "voting": false, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 10}
                        ],
                        "shareholders": [
                          {"holderId": "alex", "shareClassId": "voting", "shares": 100},
                          {"holderId": "sam", "shareClassId": "common", "shares": 100}
                        ]
                      }
                    ]
                  }]
                }
                """.formatted(election);
    }

    @Test
    void electionOnSingleOrDirectlyAssociatedCorporationIsAcceptedWithNoNilBusinessLimit() {
        var request = """
                {
                  "year": 2026,
                  "individuals": [{"id": "alex"}],
                  "corporations": [
                    {"id": "a", "schedule28Election": true},
                    {"id": "b"},
                    {"id": "c", "schedule28Election": true}
                  ],
                  "periods": [{
                    "startDate": "2026-01-01",
                    "corporations": [
                      {
                        "corporationId": "a",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}],
                        "shareholders": [{"holderId": "alex", "shareClassId": "common", "shares": 100}]
                      },
                      {
                        "corporationId": "b",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}],
                        "shareholders": [{"holderId": "alex", "shareClassId": "common", "shares": 100}]
                      },
                      {
                        "corporationId": "c",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}],
                        "shareholders": [{"holderId": "alex", "shareClassId": "common", "shares": 100}]
                      }
                    ]
                  }]
                }
                """;
        var response = Json.mapper().readTree(calculateJson(request));

        assertThat(groupIds(response)).containsExactly(List.of("a", "b", "c"));
        for (var corp : response.path("corporations").values()) {
            assertThat(corp.path("businessLimitNil").asBoolean()).isFalse();
        }
    }

    /**
     * A trustee is a shareholder for s. 256(1.2)(d) of the corporation its trust holds even where the shares passed on
     * came through that trust. The first trust holds all of B Co's non-voting common shares (half its value); the
     * second trust, Sam its trustee, is its discretionary beneficiary, and HoldCo the second's; the second trust holds
     * all of HoldCo. B Co's 100 non-voting shares are deemed the second trust's ((f)(ii)), then HoldCo's ((f)(ii)), then
     * by (d) "any shareholder of the holding corporation": the second trust, already deemed to own them, goes no
     * further, but Sam owns its HoldCo shares as its trustee (s. 104(1)), all of HoldCo's value, so is deemed to own
     * all 100. Sam owns shares of B Co, so Alex (all its votes) and Sam are a group in respect of it (s. 256(1.2)(a))
     * that controls it ((b)(i)); they're one in respect of A Co too (Sam 99 of its 100 voting shares, Alex 1): A Co and
     * B Co are associated (s. 256(1)(b)). The elector is associated with each (Alex controls it and B Co; Alex and Sam
     * it and A Co), but they are associated with each other, so it joins no two corporations that would not otherwise
     * be associated (s. 256(2)(a)(i)) and its business limit isn't nil ((b)(ii)). The engine had left the trustee out
     * with the trust, finding A Co and B Co not associated and the business limit nil.
     */
    @Test
    void aTrusteeMetAgainIsStillTheHoldingCorporationsShareholder() {
        var request = """
                {
                  "year": 2026,
                  "individuals": [{"id": "alex"}, {"id": "sam"}],
                  "trusts": [
                    {"id": "first-trust", "beneficiaries": [{"id": "second-trust"}]},
                    {"id": "second-trust", "beneficiaries": [{"id": "holdco"}]}
                  ],
                  "corporations": [
                    {"id": "a-co"},
                    {"id": "elector", "schedule28Election": true},
                    {"id": "b-co"},
                    {"id": "holdco"}
                  ],
                  "periods": [{
                    "startDate": "2026-01-01",
                    "corporations": [
                      {
                        "corporationId": "a-co",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}],
                        "shareholders": [
                          {"holderId": "sam", "shareClassId": "common", "shares": 99},
                          {"holderId": "alex", "shareClassId": "common", "shares": 1}
                        ]
                      },
                      {
                        "corporationId": "elector",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}],
                        "shareholders": [
                          {"holderId": "alex", "shareClassId": "common", "shares": 60},
                          {"holderId": "sam", "shareClassId": "common", "shares": 40}
                        ]
                      },
                      {
                        "corporationId": "b-co",
                        "shareClasses": [
                          {"id": "voting", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1},
                          {"id": "non-voting", "voting": false, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}
                        ],
                        "shareholders": [
                          {"holderId": "alex", "shareClassId": "voting", "shares": 100},
                          {"holderId": "first-trust", "shareClassId": "non-voting", "shares": 100}
                        ]
                      },
                      {
                        "corporationId": "holdco",
                        "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100, "fairMarketValuePerShare": 1}],
                        "shareholders": [{"holderId": "second-trust", "shareClassId": "common", "shares": 100}]
                      }
                    ],
                    "trustees": [{"trustId": "second-trust", "trusteeIds": ["sam"]}]
                  }]
                }
                """;
        var response = Json.mapper().readTree(calculateJson(request));

        assertThat(response.path("corporations")
                        .path("elector")
                        .path("businessLimitNil")
                        .asBoolean())
                .isFalse();
        assertThat(groupIds(response)).containsExactly(List.of("a-co", "elector", "b-co", "holdco"));
    }

    private static List<List<String>> groupIds(JsonNode response) {
        return response.path("associatedGroups")
                .valueStream()
                .map(group -> group.path("corporationIds")
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList())
                .toList();
    }

    private static String calculateJson(String json) {
        return Json.mapper().writeValueAsString(AssociationTestUtils.calculateJson(json));
    }
}
