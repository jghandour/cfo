package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.WindUpGroups;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathNormalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The shares at death calculator works a subsidiary's payout share with the wind-ups' outside associates as the
 * projection's {@link WindUpAssociates#given} does: those it is sent ({@code outsideAssociates[]}) and the request's own
 * members of the group filed outside the wind-up's group (an associated sibling wound up in its own).
 *
 * <p>Alex dies in 2026 holding OpCo's common shares and SibCo; OpCo's preferred shares (a $100,000 fixed claim) are
 * MidCo's, so MidCo's part of OpCo's payout is the claim over the payout, which OpCo's tax on its active business
 * income moves. OpCo, MidCo, TopCo and SibCo are associated (group alex) with FarCo, which the request doesn't hold:
 * SibCo's and FarCo's adjusted aggregate investment income grind the group's business limit (s. 125(5.1)(b)), so they
 * move what OpCo pays out (MidCo's part its preferred class's, OpCo's wind-up listing it by class: no payout share).
 */
class WindUpOutsideAssociatesTest implements WithAssertions {

    private static final CorporationId FARCO = CorporationId.of("farco");

    private static final String REQUEST = """
            {
              "year": 2026,
              "finalReturns": {"people": [{"dateOfDeath": "2026-06-15", "id": "p1", "name": "Alex", "age": 80}]},
              "corporations": [
                {
                  "id": "opco",
                  "name": "OpCo",
                  "associatedGroup": "alex",
                  "businessLimitShare": 1,
                  "activeBusinessIncome": 500000,
                  "windUp": {
                    "cash": 640000,
                    "shareClasses": [
                      {"id": "preferred", "paidUpCapital": 100000, "redemptionValue": 100000},
                      {"id": "common", "paidUpCapital": 0}
                    ],
                    "shareholders": [{"corporationId": "midco", "holdings": [{"shareClassId": "preferred", "shares": 1}]}],
                    "otherShareholders": [
                      {"holderId": "p1", "kind": "INDIVIDUAL", "holdings": [{"shareClassId": "common", "shares": 1}]}
                    ]
                  }
                },
                {
                  "id": "midco",
                  "name": "MidCo",
                  "associatedGroup": "alex",
                  "businessLimitShare": 0,
                  "windUp": {"subsidiaries": [{"corporationId": "opco"}]}
                },
                {
                  "id": "topco",
                  "name": "TopCo",
                  "associatedGroup": "alex",
                  "businessLimitShare": 0,
                  "windUp": {"subsidiaries": [{"corporationId": "midco"}]}
                },
                {
                  "id": "sibco",
                  "name": "SibCo",
                  "associatedGroup": "alex",
                  "businessLimitShare": 0,
                  "windUp": {"cash": 100000},
                  "opening": {"adjustedAggregateInvestmentIncome": 90000}
                }
              ],
              "fixedClaims": [{"id": "preferred", "corporationId": "opco", "shareClassId": "preferred"}],
              "holdings": [
                {"holderId": "p1", "corporationId": "opco", "sharesAdjustedCostBase": 0},
                {"holderId": "p1", "corporationId": "sibco", "sharesAdjustedCostBase": 0}
              ],
              "otherHoldings": [
                {
                  "corporationId": "opco",
                  "holderCorporationId": "midco",
                  "payoutShare": 0,
                  "fixedClaimShares": [{"claimId": "preferred"}]
                },
                {"corporationId": "midco", "holderCorporationId": "topco", "payoutShare": 1},
                {"corporationId": "topco", "payoutShare": 1}
              ],
              "outsideAssociates": [
                {"corporationId": "farco", "associatedGroup": "alex", "adjustedAggregateInvestmentIncome": 40000}
              ]
            }
            """;

    /**
     * The calculator works the payout shares with the outside associates as {@link WindUpAssociates#given} does (the
     * request's {@code outsideAssociates} those the projection sends, {@link WindUpAssociates#outside}), and files each
     * wind-up with them, so the wind-ups filed are those the routes were weighed on; without the associates the share
     * differs, so they move it.
     */
    @Test
    void thePayoutSharesAreThoseTheProjectionsAssociatesGive() {
        var request = normalized(Json.mapper().readValue(REQUEST, SharesAtDeathRequest.class));
        var farco = CorporateTaxYear.builder()
                .id(FARCO)
                .name("FarCo")
                .associatedGroup("alex")
                .opening(Opening.builder()
                        .adjustedAggregateInvestmentIncome(Money.of(40_000))
                        .build())
                .build();
        var members = new ArrayList<>(request.getCorporations());
        members.add(farco);
        var openings = new HashMap<CorporationId, Opening>();
        members.forEach(c -> openings.put(c.getId(), c.getOpening()));
        var associates = WindUpAssociates.builder()
                .members(members)
                .openings(openings)
                .shares(Map.of())
                .build();

        var withAssociates = groups(request, associates::given);
        var without = groups(request, List::copyOf);

        assertThat(associates.outside(request.getCorporations())).isEqualTo(request.getOutsideAssociates());
        assertThat(opcosPayout(withAssociates)).isNotEqualTo(opcosPayout(without));
        var worked = calculate(request);
        // Each wind-up filed takes the associates as the routes were weighed with them (s. 125(3), (5.1)): OpCo's
        // business limit ground by SibCo's and FarCo's adjusted aggregate investment income, its payout and MidCo's
        // share of it those the projection's associates give.
        for (var c : request.getCorporations()) {
            assertThat(requireNonNull(worked.corporations().get(c.getId())).getWindUp())
                    .as(c.getId().toString())
                    .isEqualTo(withAssociates.windUp(c.getId()));
        }
        assertThat(requireNonNull(worked.corporations().get(CorporationId.of("opco")))
                        .smallBusinessDeduction()
                        .businessLimit()
                        .adjustedAggregateInvestmentIncome())
                .isEqualTo(Money.of(130_000));
    }

    /** What OpCo's wind-up pays out, its tax on its business income moved by the group's business limit. */
    private static Money opcosPayout(WindUpGroups groups) {
        return groups.windUp(CorporationId.of("opco")).fundsDistributed();
    }

    private static WindUpGroups groups(
            SharesAtDeathRequest request,
            Function<Collection<CorporateTaxYear>, List<CorporateTaxYear>> withOutsideAssociates) {
        var byId = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        request.getCorporations().forEach(c -> byId.put(c.getId(), c));
        var routes = new HashMap<CorporationId, Boolean>();
        byId.keySet().forEach(id -> routes.put(id, false));
        return new WindUpGroups(
                SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class),
                request.findWindUpYear().or(request::findYear).orElseThrow(),
                request.getLawChanges(),
                List.copyOf(byId.keySet()),
                byId::get,
                List::of,
                withOutsideAssociates,
                routes,
                false);
    }

    private static SharesAtDeathRequest normalized(SharesAtDeathRequest read) {
        return SpecificationContextEngine.context()
                .getBean(SharesAtDeathNormalizer.class)
                .normalize(read);
    }

    private static SharesAtDeath calculate(SharesAtDeathRequest request) {
        return SpecificationContextEngine.context()
                .getBean(SharesAtDeathCalculator.class)
                .calculate(request);
    }
}
