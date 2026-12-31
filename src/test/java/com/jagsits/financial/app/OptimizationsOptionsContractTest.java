package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.AssumptionSweep;
import com.jagsits.financial.planning.optimization.OptimizationEngine.LawSweep;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse;
import com.jagsits.financial.planning.optimization.OptimizationEngine.Sweep.Assumption;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract, invariants, and hand-checked offer rules for {@code POST /api/v1/optimizations/options}.
 */
class OptimizationsOptionsContractTest implements WithAssertions {

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void startedAndOpenOffersOnlyOpenStartAgesAndCppSharing() {
        // Alex (born 1955) has CPP & OAS already in pay, so neither is offered; Sam (born March 1960) starts both at
        // 70, so 66-69 are offered with own=70 at index 4; couple both with CPP gets CPP_SHARING.
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER", "id": "p1", "name": "Alex",
                      "birthDate": "1955-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 80,
                      "cpp": { "_type": "ESTIMATE", "annualAt65": 12000 }, "oas": {}
                    },
                    {
                      "_type": "TAXPAYER", "id": "p2", "name": "Sam",
                      "birthDate": "1960-03-15", "retirementDate": "2020-06-30", "lifeExpectancy": 80,
                      "cpp": { "_type": "ESTIMATE", "annualAt65": 12000, "starts": { "_type": "AGE", "personId": "p2", "age": 70 } },
                      "oas": { "starts": { "_type": "AGE", "personId": "p2", "age": 70 } }
                    }
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ]
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var tree = json.valueToTree(response);

        var cppOffers = offersOfType(tree, "CPP_START_AGE");
        assertThat(cppOffers).hasSize(1);
        assertThat(cppOffers.getFirst().get("values").get("personId").asString())
                .isEqualTo("p2");
        assertThat(ints(cppOffers.getFirst().get("values").get("ages"))).containsExactly(66, 67, 68, 69);
        assertThat(ints(cppOffers.getFirst().get("own").get("ages"))).containsExactly(70);
        assertThat(cppOffers.getFirst().get("ownAt").asInt()).isEqualTo(4);

        var oasOffers = offersOfType(tree, "OAS_START_AGE");
        assertThat(oasOffers).hasSize(1);
        assertThat(ints(oasOffers.getFirst().get("values").get("ages"))).containsExactly(66, 67, 68, 69);
        assertThat(oasOffers.getFirst().get("ownAt").asInt()).isEqualTo(4);

        var cppSharing = singleOffer(tree, "CPP_SHARING");
        assertThat(cppSharing.get("values").get("shared").get(0).asBoolean()).isTrue();
        assertThat(cppSharing.get("own").get("shared").get(0).asBoolean()).isFalse();
    }

    @Test
    void incomeTargetsBoundFloorAndCeilingWithoutCrossingAndDeduplicateRrifConversion() {
        // Floor ($31,212) offers 0 and band tops up to ceiling ($95,323), excluding own; ceiling offers band tops from
        // floor up, excluding own. RRIF conversion at retirement (2026, age 65) is offered once; 71 is past death.
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 67 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 20000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                    { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 150000 } }
                  ],
                  "drawdown": {
                    "incomeTargets": [
                      { "id": "meltdown", "personId": "p1", "floor": { "_type": "FIXED", "value": 31212 }, "ceiling": { "_type": "FIXED", "value": 95323 } }
                    ]
                  }
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var tree = json.valueToTree(response);

        var floor = singleOffer(tree, "INCOME_FLOOR");
        var floorAmounts = monies(floor.get("values").get("floors"));
        assertThat(floorAmounts).startsWith(Money.ZERO).doesNotContain(Money.of(31_212));
        assertThat(floorAmounts).allSatisfy(m -> assertThat(m).isLessThanOrEqualTo(Money.of(95_323)));
        assertThat(monies(floor.get("own").get("floors"))).containsExactly(Money.of(31_212));
        assertThat(floor.get("values").get("step").asInt()).isEqualTo(1_000);

        var ceiling = singleOffer(tree, "INCOME_CEILING");
        var ceilingAmounts = monies(ceiling.get("values").get("ceilings"));
        assertThat(ceilingAmounts).startsWith(Money.of(31_212)).doesNotContain(Money.of(95_323));
        assertThat(ceilingAmounts).allSatisfy(m -> assertThat(m).isGreaterThanOrEqualTo(Money.of(31_212)));
        assertThat(monies(ceiling.get("own").get("ceilings"))).containsExactly(Money.of(95_323));
        assertThat(ceiling.get("values").get("step").asInt()).isEqualTo(1_000);

        var rrif = singleOffer(tree, "RRIF_CONVERSION");
        assertThat(rrif.get("values").get("converts")).hasSize(1);
        assertThat(rrif.get("values").get("converts").get(0).get("_type").asString())
                .isEqualTo("RETIREMENT");
    }

    @Test
    void sourceOrderDeduplicatesEquivalentOrdersAndOmitsNoOps() {
        // Chequing, TFSA, RRSP: REGISTERED_FIRST and TAX_FREE_LAST both yield [chequing, rrsp, tfsa], offered once.
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 67 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 30000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                    { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } },
                    { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "ACCOUNT", "accountId": "tfsa" },
                      { "_type": "ACCOUNT", "accountId": "rrsp" }
                    ]
                  }
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var tree = json.valueToTree(response);

        var orders = singleOffer(tree, "SOURCE_ORDER").get("values").get("orders");
        assertThat(orders).hasSize(1);
        assertThat(orders.get(0).get("rule").asString()).isEqualTo("REGISTERED_FIRST");
    }

    @Test
    void sourceOrderPoolsOffersCorporatePoolOrdersAndEachYearGainsWithoutActiveBusiness() {
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 100000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                    { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 30000 } }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "tfsa" },
                      { "_type": "DIVIDENDS", "corporationId": "holdco", "pool": "GENERAL_RATE_INCOME_POOL" },
                      { "_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NERDTOH" },
                      { "_type": "DIVIDENDS", "corporationId": "holdco", "pool": "CAPITAL_DIVIDEND_ACCOUNT" },
                      { "_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE" }
                    ]
                  },
                  "corporations": [
                    {
                      "id": "holdco", "name": "HoldCo",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "opening": { "notional": { "cda": 50000 } },
                      "accounts": [
                        { "id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": { "_type": "LISTED", "investments": [{ "id": "portfolio", "name": "Portfolio", "balance": 1000000 }] } },
                        { "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }
                      ]
                    }
                  ]
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var tree = json.valueToTree(response);

        var rules = fieldStrings(singleOffer(tree, "SOURCE_ORDER").get("values").get("orders"), "rule");
        assertThat(rules).containsExactly("CORPORATIONS_FIRST", "CAPITAL_DIVIDENDS_FIRST", "RDTOH_RECOVERY_FIRST");

        var gains = singleOffer(tree, "GAINS_REALIZED");
        assertThat(gains.get("values").get("realizings")).hasSize(1);
        assertThat(gains.get("values").get("realizings").get(0).get("_type").asString())
                .isEqualTo("EACH");
        assertThat(gains.get("own").get("realizings").get(0).get("_type").asString())
                .isEqualTo("NEVER");
    }

    @Test
    void strategiesOfferDistinctPresetsAndExcludeMatchedPlanStrategy() {
        var unmatched = options(strategiesCouplePlanJson(false));
        var matched = options(strategiesCouplePlanJson(true));

        assertInvariants(unmatched, LocalDate.parse("2026-01-01"));
        assertInvariants(matched, LocalDate.parse("2026-01-01"));

        var unmatchedStrat = singleOffer(json.valueToTree(unmatched), "STRATEGY");
        var matchedStrat = singleOffer(json.valueToTree(matched), "STRATEGY");

        var unmatchedNames = fieldStrings(unmatchedStrat.get("values").get("presets"), "strategy");
        var matchedNames = fieldStrings(matchedStrat.get("values").get("presets"), "strategy");

        assertThat(unmatchedNames)
                .contains("BALANCED", "RRSP_MELTDOWN", "FILL_THE_BRACKET", "UNDER_THE_OAS_RECOVERY_THRESHOLD");
        assertThat(unmatchedStrat.get("own").has("presets")).isFalse();

        assertThat(matchedNames).doesNotContain("BALANCED");
        assertThat(matchedNames).contains("RRSP_MELTDOWN", "FILL_THE_BRACKET", "UNDER_THE_OAS_RECOVERY_THRESHOLD");
        assertThat(fieldStrings(matchedStrat.get("own").get("presets"), "strategy"))
                .containsExactly("BALANCED");
    }

    @Test
    void salaryTargetOffersOtherLimitsExcludingOwn() {
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51 },
                    { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51 }
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "incomes": [
                    { "_type": "SALARY", "id": "alex-salary", "name": "Alex salary", "personId": "p1", "payerId": "opco", "amount": { "_type": "MOST_RRSP_ROOM" }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-12-15" }, "eiExempt": true },
                    { "_type": "SALARY", "id": "sam-salary", "name": "Sam salary", "personId": "p2", "payerId": "opco", "amount": { "_type": "YMPE" }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-12-15" }, "eiExempt": true }
                  ],
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "opco", "name": "OpCo",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 400000, "annualReturnRate": 0 }]
                    }
                  ],
                  "relationships": [{ "_type": "UNION", "personIds": ["p1", "p2"] }]
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var offers = offersOfType(json.valueToTree(response), "SALARY_TARGET");
        assertThat(offers).hasSize(2);

        var alex = offers.stream()
                .filter(o -> o.get("values").get("incomeId").asString().equals("alex-salary"))
                .findFirst()
                .orElseThrow();
        assertThat(fieldStrings(alex.get("values").get("targets"), "_type")).containsExactly("YMPE", "YAMPE");
        assertThat(fieldStrings(alex.get("own").get("targets"), "_type")).containsExactly("MOST_RRSP_ROOM");

        var sam = offers.stream()
                .filter(o -> o.get("values").get("incomeId").asString().equals("sam-salary"))
                .findFirst()
                .orElseThrow();
        assertThat(fieldStrings(sam.get("values").get("targets"), "_type")).containsExactly("YAMPE", "MOST_RRSP_ROOM");
        assertThat(fieldStrings(sam.get("own").get("targets"), "_type")).containsExactly("YMPE");
    }

    @Test
    void corporationClosingOffersNeverWhenAllOtherCandidateDatesAreOutsideWindow() {
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "opco", "name": "OpCo", "associatedGroup": "family",
                      "shareholders": [{ "holderId": "holdco" }],
                      "closes": { "_type": "DATE", "date": "2026-12-31" },
                      "businessIncome": { "amount": { "_type": "FIXED", "value": 100000 } },
                      "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                    },
                    {
                      "id": "holdco", "name": "HoldCo", "associatedGroup": "family",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                    }
                  ]
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var closing = singleOffer(json.valueToTree(response), "CORPORATION_CLOSING");
        assertThat(fieldStrings(closing.get("values").get("closings"), "_type")).containsExactly("NEVER");
        assertThat(closing.get("own")
                        .get("closings")
                        .get(0)
                        .get("closes")
                        .get("date")
                        .asString())
                .isEqualTo("2026-12-31");
    }

    @Test
    void corporateGainsWindowsAreBoundedByBusinessEndAndCandidateClosings() {
        // Business income ends at p2's retirement: HoldCo's gains offer every year, until p2's retirement, and from it.
        var businessEnd = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2026-12-31", "lifeExpectancy": 51 },
                    { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1976-01-01", "retirementDate": "2026-12-31", "lifeExpectancy": 51 }
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "holdco", "name": "HoldCo",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "businessIncome": { "amount": { "_type": "FIXED", "value": 50000 }, "ends": { "_type": "RETIREMENT", "personId": "p2" } },
                      "accounts": [
                        { "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 },
                        { "id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": { "_type": "LISTED", "investments": [{ "id": "fund", "name": "Fund", "balance": 100000, "adjustedCostBase": 50000, "annualReturnRate": 0 }] } }
                      ]
                    }
                  ],
                  "relationships": [{ "_type": "UNION", "personIds": ["p1", "p2"] }]
                }
                """);
        var businessGains = singleOffer(json.valueToTree(businessEnd), "GAINS_REALIZED")
                .get("values")
                .get("realizings");
        assertThat(businessGains).hasSize(3);
        assertThat(businessGains.get(1).get("gains").get("ends").get("personId").asString())
                .isEqualTo("p2");
        assertThat(businessGains
                        .get(2)
                        .get("gains")
                        .get("starts")
                        .get("personId")
                        .asString())
                .isEqualTo("p2");

        // OpCo with no business end gets candidate closings (p1 retirement, p1 age 65), bounding its realizing windows.
        var closingBound = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2027-12-31", "lifeExpectancy": 66 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "opco", "name": "OpCo", "associatedGroup": "family",
                      "shareholders": [{ "holderId": "holdco" }],
                      "businessIncome": { "amount": { "_type": "FIXED", "value": 100000 } },
                      "accounts": [
                        { "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 },
                        { "id": "opco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": { "_type": "LISTED", "investments": [{ "id": "fund", "name": "Fund", "balance": 100000, "adjustedCostBase": 50000, "annualReturnRate": 0 }] } }
                      ]
                    },
                    {
                      "id": "holdco", "name": "HoldCo", "associatedGroup": "family",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                    }
                  ]
                }
                """);
        var closingTree = json.valueToTree(closingBound);
        assertThat(singleOffer(closingTree, "CORPORATION_CLOSING").get("values").get("closings"))
                .hasSize(2);
        // Every year + until/from retirement + until/from age 65 = 5 realizings.
        assertThat(singleOffer(closingTree, "GAINS_REALIZED").get("values").get("realizings"))
                .hasSize(5);
    }

    @Test
    void earlierEstateWindUpOmitsDividendEndAndCorporationClosingPastWindUp() {
        // Alex dies at end of 2026 with no heir -> HoldCo & OpCo wind up 2027-01-01; Sam's later retirement/death
        // cannot be offered as INCOME_END or CORPORATION_CLOSING.
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 60 },
                    { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1966-01-01", "retirementDate": "2027-06-30", "lifeExpectancy": 62 }
                  ],
                  "relationships": [{ "_type": "UNION", "personIds": ["p1", "p2"], "endDate": "2026-03-01", "type": "COMMON_LAW" }],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p2" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 50000, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    { "id": "holdco", "name": "HoldCo", "shareholders": [{ "holderId": "p1" }], "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0 }] },
                    { "id": "opco", "name": "OpCo", "shareholders": [{ "holderId": "holdco" }], "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 50000, "annualReturnRate": 0 }] }
                  ],
                  "incomes": [
                    { "id": "dividend-sam", "personId": "p2", "_type": "DIVIDEND", "payerId": "holdco", "amount": { "_type": "FIXED", "value": 5000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-07-01" }, "ends": { "_type": "DATE", "date": "2026-12-31" }, "dividendType": "NON_ELIGIBLE" }
                  ]
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var tree = json.valueToTree(response);
        assertThat(offersOfType(tree, "INCOME_END")).isEmpty();
        assertThat(offersOfType(tree, "CORPORATION_CLOSING")).isEmpty();
    }

    @Test
    void trustAllocationOffersKeepAndEachBeneficiaryIncludingCorporateBeneficiary() {
        var response = options("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 57 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "opco", "name": "OpCo",
                      "shareholders": [{ "holderId": "family-trust", "holdings": [{ "shareClassId": "common", "shares": 100 }] }],
                      "shareClasses": [{ "id": "common", "_type": "COMMON" }],
                      "opening": { "notional": { "nonEligibleRdtoh": 30667 } },
                      "dividends": [{ "id": "to-trust", "name": "To the trust", "shareClassId": "common", "amount": { "_type": "FIXED", "value": 90000 }, "type": "NON_ELIGIBLE", "frequency": "SINGLE", "starts": { "_type": "DATE", "date": "2026-06-30" } }],
                      "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 200000, "annualReturnRate": 0 }]
                    },
                    {
                      "id": "holdco", "name": "HoldCo",
                      "shareholders": [{ "holderId": "p1", "holdings": [{ "shareClassId": "common", "shares": 100 }] }],
                      "shareClasses": [{ "id": "common", "_type": "COMMON" }],
                      "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                    }
                  ],
                  "trusts": [
                    { "id": "family-trust", "name": "Family trust", "created": "2026-01-01", "beneficiaries": [{ "beneficiaryId": "p1" }, { "beneficiaryId": "holdco" }] }
                  ]
                }
                """);

        assertInvariants(response, LocalDate.parse("2026-01-01"));
        var trust = singleOffer(json.valueToTree(response), "TRUST_ALLOCATION");
        var allocations = trust.get("values").get("allocations");
        assertThat(allocations).hasSize(3);
        assertThat(allocations.get(0).get("_type").asString()).isEqualTo("KEEP");
        assertThat(allocations.get(1).get("shares").get(0).get("beneficiaryId").asString())
                .isEqualTo("p1");
        assertThat(allocations.get(2).get("shares").get(0).get("beneficiaryId").asString())
                .isEqualTo("holdco");
        assertThat(trust.get("own").get("allocations").get(0).get("_type").asString())
                .isEqualTo("EQUAL");
    }

    private OptionsResponse options(String planJson) {
        var request = json.readValue("{ \"plan\": " + planJson + " }", OptionsRequest.class);
        return optimizer.options(request);
    }

    private void assertInvariants(OptionsResponse response, LocalDate expectedStart) {
        assertThat(response.startDate()).isEqualTo(expectedStart);
        var assumptions = response.sweeps().stream()
                .filter(AssumptionSweep.class::isInstance)
                .map(s -> ((AssumptionSweep) s).getAssumption())
                .toList();
        assertThat(assumptions)
                .containsExactly(Assumption.ANNUAL_RETURN_RATE, Assumption.INFLATION_RATE, Assumption.WAGE_GROWTH_RATE);
        assertThat(response.sweeps().stream().filter(LawSweep.class::isInstance).count())
                .isEqualTo(1);
        for (var offer : json.valueToTree(response).get("variables")) {
            assertThat(offer.get("values").get("_type").asString())
                    .isEqualTo(offer.get("own").get("_type").asString());
            var ownAt = offer.get("ownAt");
            if (ownAt != null && !ownAt.isNull()) {
                assertThat(ownAt.intValue()).isGreaterThanOrEqualTo(0);
            }
        }
    }

    private static List<JsonNode> offersOfType(JsonNode tree, String type) {
        var matches = new ArrayList<JsonNode>();
        for (var offer : tree.get("variables")) {
            if (type.equals(offer.get("values").get("_type").asString())) {
                matches.add(offer);
            }
        }
        return matches;
    }

    private static JsonNode singleOffer(JsonNode tree, String type) {
        var matches = offersOfType(tree, type);
        if (matches.size() != 1) {
            throw new AssertionError("Expected 1 offer of type " + type + ", found " + matches.size());
        }
        return matches.getFirst();
    }

    private static List<Integer> ints(JsonNode array) {
        var out = new ArrayList<Integer>();
        array.forEach(n -> out.add(n.asInt()));
        return out;
    }

    private static List<Money> monies(JsonNode array) {
        var out = new ArrayList<Money>();
        array.forEach(n -> out.add(Money.of(n.asString())));
        return out;
    }

    private static List<String> fieldStrings(JsonNode array, String field) {
        var out = new ArrayList<String>();
        array.forEach(n -> out.add(n.get(field).asString()));
        return out;
    }

    private static String strategiesCouplePlanJson(boolean matchedBalanced) {
        String sources = matchedBalanced ? """
                  [
                    { "_type": "ACCOUNT", "accountId": "chequing" },
                    { "_type": "ACCOUNT", "accountId": "investments" },
                    { "_type": "ACCOUNT", "accountId": "rrsp" },
                    { "_type": "ACCOUNT", "accountId": "tfsa" }
                  ]
                  """ : """
                  [
                    { "_type": "ACCOUNT", "accountId": "chequing" },
                    { "_type": "ACCOUNT", "accountId": "tfsa" },
                    { "_type": "ACCOUNT", "accountId": "rrsp" },
                    { "_type": "ACCOUNT", "accountId": "investments" }
                  ]
                  """;
        String split = matchedBalanced ? "EQUALIZE" : "IN_ORDER";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 90, "oas": {} },
                    { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1966-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 90, "oas": {} }
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 50000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                    { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p2", "holdings": { "_type": "SUMMARY", "balance": 100000 } },
                    { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 500000 } },
                    { "id": "investments", "name": "Investments", "_type": "NON_REGISTERED", "ownerId": "p2", "holdings": { "_type": "SUMMARY", "balance": 200000 } }
                  ],
                  "drawdown": { "sources": %s, "split": "%s" }
                }
                """.formatted(sources, split);
    }
}
