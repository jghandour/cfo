package com.jagsits.financial.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.simulation.StressEngine.StressRequest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract and invariant tests for POST /api/v1/simulations/stress: stress outcomes against the base plan, summary
 * counts and worst-case selection, non-applying cases, market paths at dates/events, tax-rule changes and historical
 * runs.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
@Tag("contract")
class StressSimulationContractTest implements WithAssertions {

    private static final String TWO_YEAR_TFSA_PLAN = """
            {
              "startDate": "2026-01-01",
              "people": [
                {
                  "_type": "TAXPAYER",
                  "id": "p1",
                  "name": "Alex",
                  "birthDate": "1980-01-01",
                  "retirementDate": "2020-01-01",
                  "lifeExpectancy": 47
                }
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0.05},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1",
                  "holdings": {"_type": "SUMMARY", "balance": 100000}}
              ]
            }
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    StressEngine stress;

    @Autowired
    JsonMapper json;

    @Test
    void presetsCrashInflationAndEarlyDeath() throws Exception {
        var response = postStress("""
                {
                  "plan": %s,
                  "cases": [
                    {"_type": "PRESET", "preset": "CRASH_AT_RETIREMENT"},
                    {"_type": "PRESET", "preset": "LOST_DECADE"},
                    {"_type": "PRESET", "preset": "HIGH_INFLATION"},
                    {"_type": "PRESET", "preset": "EARLY_DEATH"}
                  ]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN));

        assertStressInvariants(response);
        var cases = response.path("cases");
        assertThat(cases).hasSize(4);

        // CRASH_AT_RETIREMENT and LOST_DECADE reduce both nominal and real toHeirs.
        assertThat(toHeirsChange(cases.get(0), "nominal")).isLessThan(Money.ZERO);
        assertThat(toHeirsChange(cases.get(1), "nominal")).isLessThan(Money.ZERO);
        assertThat(toHeirs(cases.get(0), "nominal")).isLessThan(toHeirs(cases.get(1), "nominal"));

        // HIGH_INFLATION leaves nominal toHeirs unchanged on a 0%-inflation plan while reducing real toHeirs.
        assertThat(toHeirsChange(cases.get(2), "nominal")).isEqualTo(Money.ZERO);
        assertThat(toHeirsChange(cases.get(2), "real")).isLessThan(Money.ZERO);

        // EARLY_DEATH (5 years after retirement, past life expectancy) does not apply.
        assertThat(cases.get(3).path("applies").asBoolean()).isFalse();
        assertThat(cases.get(3).path("personId").asString()).isEqualTo("p1");
    }

    @Test
    void casesThatChangeNothingMatchBasePlan() throws Exception {
        var response = postStress("""
                {
                  "plan": %s,
                  "cases": [
                    {"_type": "LONGER_LIFE", "age": 45, "name": "Everyone to 45"},
                    {"_type": "EARLY_DEATH", "personId": "p1", "yearsAfterRetirement": 10, "name": "Past life expectancy"}
                  ]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN));

        assertStressInvariants(response);
        for (var c : response.path("cases")) {
            assertThat(c.path("applies").asBoolean()).isFalse();
            assertThat(c.path("outcome")).isEqualTo(response.path("plan"));
        }
    }

    @Test
    void crashHoldingExpectedAtNothingStillDropsByExcessReturn() throws Exception {
        var response = postStress("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      {
                        "_type": "TAXPAYER",
                        "id": "p1",
                        "name": "Alex",
                        "birthDate": "1980-01-01",
                        "retirementDate": "2020-01-01",
                        "lifeExpectancy": 46
                      }
                    ],
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0.05},
                    "budget": {"ageBasisPersonId": "p1"},
                    "accounts": [
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                      {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1",
                        "holdings": {"_type": "LISTED", "investments": [
                          {"id": "flat", "name": "Flat fund", "balance": 100000, "annualReturnRate": 0}
                        ]}}
                    ]
                  },
                  "cases": [{"_type": "PRESET", "preset": "CRASH_NOW"}]
                }
                """);

        assertStressInvariants(response);
        var crashed = response.path("cases").get(0);
        assertThat(toHeirs(crashed, "nominal")).isEqualTo(Money.of("70000"));
        assertThat(toHeirsChange(crashed, "nominal")).isEqualTo(Money.of("-30000"));
    }

    @Test
    void crashCausesShortfallOnTightPlan() throws Exception {
        var response = postStress("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      {
                        "_type": "TAXPAYER",
                        "id": "p1",
                        "name": "Alex",
                        "birthDate": "1980-01-01",
                        "retirementDate": "2020-01-01",
                        "lifeExpectancy": 47
                      }
                    ],
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0.05},
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        {"id": "car", "name": "Car", "amount": {"_type": "FIXED", "value": 21000,
                          "growth": {"_type": "NONE"}}, "frequency": "SINGLE",
                          "starts": {"_type": "DATE", "date": "2027-01-01"}}
                      ]
                    },
                    "accounts": [
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                      {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1",
                        "holdings": {"_type": "SUMMARY", "balance": 20000}}
                    ]
                  },
                  "cases": [{"_type": "PRESET", "preset": "CRASH_AT_RETIREMENT"}]
                }
                """);

        assertStressInvariants(response);
        assertThat(response.path("plan").path("funded").asBoolean()).isTrue();
        var crashed = response.path("cases").get(0).path("outcome");
        assertThat(crashed.path("funded").asBoolean()).isFalse();
        assertThat(crashed.path("firstShortfallYear").asInt()).isEqualTo(2027);
        assertThat(Money.of(crashed.path("amounts")
                        .path("nominal")
                        .path("shortfall")
                        .decimalValue()))
                .isGreaterThan(Money.ZERO);
    }

    @Test
    void marketCrashDoesNotReduceRealPropertyValue() throws Exception {
        var response = postStress("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      {
                        "_type": "TAXPAYER",
                        "id": "p1",
                        "name": "Alex",
                        "birthDate": "1980-01-01",
                        "retirementDate": "2020-01-01",
                        "lifeExpectancy": 47
                      }
                    ],
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0.02, "annualReturnRate": 0.05},
                    "budget": {"ageBasisPersonId": "p1"},
                    "accounts": [
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                    ],
                    "properties": [
                      {"id": "home", "name": "Home", "type": "HOME", "principalResidence": true,
                        "ownerId": "p1", "value": 500000}
                    ]
                  },
                  "cases": [{"_type": "PRESET", "preset": "CRASH_NOW"}]
                }
                """);

        assertStressInvariants(response);
        assertThat(toHeirsChange(response.path("cases").get(0), "nominal")).isEqualTo(Money.ZERO);
    }

    @Test
    void marketPathAtDateAgeAndEvent() throws Exception {
        var response = postStress("""
                {
                  "plan": %s,
                  "cases": [
                    {"_type": "MARKET", "name": "March 2027", "from": "AT",
                      "at": {"_type": "DATE", "date": "2027-03-01"},
                      "path": [{"excessReturnRate": -0.3}]},
                    {"_type": "MARKET", "name": "Age 47", "from": "AT",
                      "at": {"_type": "AGE", "personId": "p1", "age": 47},
                      "path": [{"excessReturnRate": -0.3}]},
                    {"_type": "MARKET", "name": "Year after retirement (before start)", "from": "AT",
                      "at": {"_type": "YEAR_AFTER", "event": {"_type": "RETIREMENT", "personId": "p1"}},
                      "path": [{"excessReturnRate": -0.3}]}
                  ]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN));

        assertStressInvariants(response);
        var cases = response.path("cases");
        // Both March 2027 and age 47 fall in 2027, producing the same reduced toHeirs.
        assertThat(toHeirsChange(cases.get(0), "nominal")).isLessThan(Money.ZERO);
        assertThat(cases.get(0).path("outcome")).isEqualTo(cases.get(1).path("outcome"));
        // Year after 2020 retirement is 2021 (before the 2026 plan start), leaving toHeirs unchanged.
        assertThat(toHeirsChange(cases.get(2), "nominal")).isEqualTo(Money.ZERO);
    }

    @Test
    void taxRulesCapitalGainsInclusionWithCarriedForwardLosses() throws Exception {
        var response = postStress("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      {
                        "_type": "TAXPAYER",
                        "id": "p1",
                        "name": "Alex",
                        "birthDate": "1961-01-01",
                        "retirementDate": "2026-01-01",
                        "lifeExpectancy": 66,
                        "opening": {"netCapitalLosses": {"2025": 50000}}
                      }
                    ],
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                    "budget": {"ageBasisPersonId": "p1", "expenses": []},
                    "accounts": [
                      {"id": "investments", "name": "Investments", "_type": "NON_REGISTERED", "ownerId": "p1",
                        "holdings": {"_type": "SUMMARY", "balance": 400000, "adjustedCostBase": 0, "annualReturnRate": 0}},
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1",
                        "balance": 0, "annualReturnRate": 0}
                    ]
                  },
                  "cases": [
                    {"_type": "PRESET", "preset": "CAPITAL_GAINS_TWO_THIRDS"},
                    {"_type": "TAX_RULES", "name": "Gains at 3/4", "changes": [
                      {"_type": "CAPITAL_GAINS_INCLUSION", "yearsAfterStart": 0, "rate": 0.75}
                    ]}
                  ]
                }
                """);

        assertStressInvariants(response);
        var twoThirds = response.path("cases").get(0);
        var threeQuarters = response.path("cases").get(1);
        assertThat(toHeirsChange(twoThirds, "nominal")).isLessThan(Money.ZERO);
        assertThat(toHeirs(threeQuarters, "nominal")).isLessThan(toHeirs(twoThirds, "nominal"));
        assertThat(response.path("summary").path("worst").path("nominal").asInt())
                .isEqualTo(1);
    }

    @Test
    void historicalPresetMatchesOwnHistoricalCase() throws Exception {
        var response = postStress("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      {
                        "_type": "TAXPAYER",
                        "id": "p1",
                        "name": "Alex",
                        "birthDate": "1980-01-01",
                        "retirementDate": "2020-01-01",
                        "lifeExpectancy": 47
                      }
                    ],
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0.05},
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        {"id": "car", "name": "Car", "amount": {"_type": "FIXED", "value": 21000,
                          "growth": {"_type": "NONE"}}, "frequency": "SINGLE",
                          "starts": {"_type": "DATE", "date": "2027-01-01"}}
                      ]
                    },
                    "accounts": [
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                      {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1",
                        "holdings": {"_type": "SUMMARY", "balance": 25000}}
                    ]
                  },
                  "cases": [
                    {"_type": "PRESET", "preset": "HISTORICAL"},
                    {"_type": "HISTORICAL", "from": "RETIREMENT", "name": "History from the retirement"}
                  ]
                }
                """);

        assertStressInvariants(response);
        var preset = response.path("cases").get(0);
        var own = response.path("cases").get(1);
        assertThat(preset.path("outcome")).isEqualTo(own.path("outcome"));
        assertThat(preset.path("history")).isEqualTo(own.path("history"));
        assertThat(preset.path("outcome").path("funded").asBoolean()).isFalse();
        assertThat(preset.path("history").path("startYears").asInt()).isGreaterThan(50);
        assertThat(preset.path("history").path("shortStarts")).isNotEmpty();
        assertThat(preset.path("history").path("worstStartYear").asInt()).isPositive();
    }

    @Test
    void refusesInvalidStressRequests() {
        assertRefused(
                """
                {
                  "plan": %s,
                  "cases": [{ "_type": "EARLY_DEATH", "yearsAfterRetirement": 5, "personId": "nobody" }]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN),
                ValidationError.of("cases[0].personId", "must name a taxpayer in the plan"));

        assertRefused(
                """
                {
                  "plan": %s,
                  "cases": [
                    { "_type": "MARKET", "from": "AT", "path": [{ "excessReturnRate": -0.3 }] },
                    { "_type": "MARKET", "from": "START", "at": { "_type": "DATE", "date": "2027-03-01" }, "path": [{ "excessReturnRate": -0.3 }] },
                    { "_type": "HISTORICAL", "from": "AT", "at": { "_type": "PENSION_START", "personId": "p1", "pension": "CPP" } },
                    { "_type": "MARKET", "from": "AT", "at": { "_type": "AGE", "personId": "nobody", "age": 47 }, "path": [{ "excessReturnRate": -0.3 }] }
                  ]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN),
                ValidationError.of("cases[0].at", "must not be null when from is AT"),
                ValidationError.of("cases[1].at", "must be empty unless from is AT"),
                ValidationError.of(
                        "cases[2].at", "must be a date, a retirement, an age or a death, or the January after one"),
                ValidationError.of("cases[3].personId", "must name a taxpayer in the plan"));

        assertRefused("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1980-01-01",
                        "retirementDate": "2020-01-01", "lifeExpectancy": 47 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0.05 },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0 }
                    ]
                  },
                  "cases": [{ "_type": "PRESET", "preset": "CRASH_AT_RETIREMENT" }]
                }
                """, ValidationError.of("plan.budget", "must not be null"));

        var twentyOneCases = IntStream.range(0, 21)
                .mapToObj(_ -> "{\"_type\": \"PRESET\", \"preset\": \"CRASH_NOW\"}")
                .collect(Collectors.joining(", "));
        assertRefused(
                """
                {
                  "plan": %s,
                  "cases": [%s]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN, twentyOneCases),
                ValidationError.of("cases", "size must be between 0 and 20"));
    }

    private void assertRefused(String requestBody, ValidationError... expected) {
        var request = json.readValue(requestBody, StressRequest.class);
        assertThatThrownBy(() -> stress.stress(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }

    private JsonNode postStress(String requestBody) throws Exception {
        var result = mvc.perform(post("/api/v1/simulations/stress")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andReturn()
                .getResponse();
        assertThat(result.getStatus()).as(result.getContentAsString()).isEqualTo(200);
        return json.readTree(result.getContentAsString(StandardCharsets.UTF_8));
    }

    private void assertStressInvariants(JsonNode response) {
        var plan = response.path("plan");
        var planNominal = toHeirs(plan, "nominal");
        var planReal = toHeirs(plan, "real");
        assertThat(toHeirsChange(plan, "nominal")).isEqualTo(Money.ZERO);
        assertThat(toHeirsChange(plan, "real")).isEqualTo(Money.ZERO);

        var cases = response.path("cases");
        int funded = 0;
        var shortRuns = new ArrayList<Integer>();
        var nominals = new ArrayList<Money>();
        var reals = new ArrayList<Money>();
        for (int i = 0; i < cases.size(); i++) {
            var c = cases.get(i);
            var outcome = c.path("outcome");
            var caseNominal = toHeirs(outcome, "nominal");
            var caseReal = toHeirs(outcome, "real");
            assertThat(toHeirsChange(outcome, "nominal")).isEqualTo(caseNominal.minus(planNominal));
            assertThat(toHeirsChange(outcome, "real")).isEqualTo(caseReal.minus(planReal));
            if (!c.path("applies").asBoolean()) {
                assertThat(outcome).isEqualTo(plan);
            }
            boolean isFunded = outcome.path("funded").asBoolean();
            BigDecimal shortfall =
                    outcome.path("amounts").path("nominal").path("shortfall").decimalValue();
            if (isFunded) {
                funded++;
                assertThat(outcome.has("firstShortfallYear")).isFalse();
                assertThat(shortfall).isEqualByComparingTo(BigDecimal.ZERO);
            } else {
                shortRuns.add(i);
                assertThat(outcome.has("firstShortfallYear")).isTrue();
                assertThat(shortfall).isPositive();
            }
            nominals.add(caseNominal);
            reals.add(caseReal);
        }

        var summary = response.path("summary");
        assertThat(summary.path("funded").asInt()).isEqualTo(funded);
        var reportedShortRuns = new ArrayList<Integer>();
        summary.path("shortRuns").forEach(n -> reportedShortRuns.add(n.asInt()));
        assertThat(reportedShortRuns).containsExactlyElementsOf(shortRuns);
        if (!cases.isEmpty()) {
            int worstNominal = summary.path("worst").path("nominal").asInt();
            int worstReal = summary.path("worst").path("real").asInt();
            assertThat(nominals.get(worstNominal)).isEqualTo(Collections.min(nominals));
            assertThat(reals.get(worstReal)).isEqualTo(Collections.min(reals));
        }
    }

    @Test
    void projectsOneStressCase() throws Exception {
        var stressResponse = postStress("""
                {
                  "plan": %s,
                  "cases": [{"_type": "PRESET", "preset": "CRASH_AT_RETIREMENT"}]
                }
                """.formatted(TWO_YEAR_TFSA_PLAN));
        var outcome = stressResponse.path("cases").get(0).path("outcome");
        assertThat(outcome.path("lastYear").asInt()).isEqualTo(2027);
        assertThat(outcome.has("lowestReserve")).isTrue();

        var projectedResult = mvc.perform(post("/api/v1/simulations/stress/project")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "plan": %s,
                                  "stressCase": {"_type": "PRESET", "preset": "CRASH_AT_RETIREMENT"}
                                }
                                """.formatted(TWO_YEAR_TFSA_PLAN)))
                .andReturn()
                .getResponse();
        assertThat(projectedResult.getStatus()).isEqualTo(200);
        var projected = json.readTree(projectedResult.getContentAsString(StandardCharsets.UTF_8));
        assertThat(projected.path("years")).hasSize(2);
        var projectedEndToHeirs = Money.of(projected
                .path("summary")
                .path("milestones")
                .get(projected.path("summary").path("milestones").size() - 1)
                .path("nominal")
                .path("toHeirs")
                .decimalValue());
        assertThat(projectedEndToHeirs).isEqualTo(toHeirs(outcome, "nominal"));

        var invalidStart = mvc.perform(post("/api/v1/simulations/stress/project")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "plan": %s,
                                  "stressCase": {"_type": "PRESET", "preset": "CRASH_AT_RETIREMENT"},
                                  "startYear": 1999
                                }
                                """.formatted(TWO_YEAR_TFSA_PLAN)))
                .andReturn()
                .getResponse();
        assertThat(invalidStart.getStatus()).isEqualTo(400);
        var problem = json.readTree(invalidStart.getContentAsString(StandardCharsets.UTF_8));
        assertThat(problem.path("errors").get(0).path("field").asString()).isEqualTo("startYear");
    }

    private static Money toHeirs(JsonNode node, String basis) {
        var outcome = node.has("outcome") ? node.path("outcome") : node;
        return Money.of(outcome.path("amounts").path(basis).path("toHeirs").decimalValue());
    }

    private static Money toHeirsChange(JsonNode node, String basis) {
        var outcome = node.has("outcome") ? node.path("outcome") : node;
        return Money.of(
                outcome.path("amounts").path(basis).path("toHeirsChange").decimalValue());
    }
}
