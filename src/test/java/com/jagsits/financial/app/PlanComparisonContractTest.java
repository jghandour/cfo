package com.jagsits.financial.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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

@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
@Tag("contract")
class PlanComparisonContractTest implements WithAssertions {

    private static final String BASE_PLAN = """
            {
              "startDate": "2026-01-01",
              "people": [
                {
                  "_type": "TAXPAYER",
                  "id": "p1",
                  "name": "Alex",
                  "birthDate": "1966-01-01",
                  "retirementDate": "2031-01-01",
                  "lifeExpectancy": 65,
                  "cpp": {"_type": "ESTIMATE", "annualAt65": 15000, "starts": {"_type": "AGE", "personId": "p1", "age": 65}}
                }
              ],
              "assumptions": {"inflationRate": 0.02, "wageGrowthRate": 0.02, "shelterRate": 0.02, "annualReturnRate": 0.05},
              "budget": {
                "ageBasisPersonId": "p1",
                "expenses": [
                  {"id": "living", "name": "Living", "amount": {"_type": "FIXED", "value": 30000}}
                ]
              },
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000},
                {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1",
                  "holdings": {"_type": "SUMMARY", "balance": 400000}}
              ]
            }
            """;

    private static final String HIGHER_RETURN_PLAN =
            BASE_PLAN.replace("\"annualReturnRate\": 0.05", "\"annualReturnRate\": 0.07");

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper mapper;

    @Test
    void compareIdenticalPlansProducesZeroNeutralDeltas() throws Exception {
        var body = """
                {"baseline": %s, "comparison": %s}
                """.formatted(BASE_PLAN, BASE_PLAN);

        var res = postJson("/api/v1/projections/compare", body, 200);

        assertThat(res.path("fundingStatus").asString()).isEqualTo("BOTH_FUNDED");
        assertThat(res.path("deltas")
                        .path("real")
                        .path("toHeirs")
                        .path("amount")
                        .decimalValue())
                .isZero();
        assertThat(res.path("deltas")
                        .path("real")
                        .path("toHeirs")
                        .path("direction")
                        .asString())
                .isEqualTo("NEUTRAL");
        assertThat(res.path("years")).isNotEmpty();
        assertThat(res.path("years")
                        .get(0)
                        .path("deltas")
                        .path("real")
                        .path("netWorth")
                        .path("amount")
                        .decimalValue())
                .isZero();
    }

    @Test
    void compareHigherReturnPlanShowsFavourableHeirsDelta() throws Exception {
        var body = """
                {"baseline": %s, "comparison": %s}
                """.formatted(BASE_PLAN, HIGHER_RETURN_PLAN);

        var res = postJson("/api/v1/projections/compare", body, 200);

        assertThat(res.path("fundingStatus").asString()).isEqualTo("BOTH_FUNDED");
        var heirsDelta = res.path("deltas").path("real").path("toHeirs");
        assertThat(heirsDelta.path("amount").decimalValue()).isPositive();
        assertThat(heirsDelta.path("direction").asString()).isEqualTo("FAVOURABLE");
        assertThat(heirsDelta.path("rate").decimalValue()).isPositive();
    }

    @Test
    void compareReportsValidationErrorsUnderSidePrefix() throws Exception {
        var body = """
                {"baseline": %s, "comparison": {"startDate": "2026-01-01"}}
                """.formatted(BASE_PLAN);

        var res = postJson("/api/v1/projections/compare", body, 400);

        assertThat(res.path("errors")).isNotEmpty();
        assertThat(res.path("errors").get(0).path("field").asString()).startsWith("comparison.");
    }

    @Test
    void stressCompareAlignsMismatchedHorizonsForLongevity() throws Exception {
        var body = """
                {
                  "plan": %s,
                  "stressCase": {"_type": "LONGER_LIFE", "age": 70}
                }
                """.formatted(BASE_PLAN);

        var res = postJson("/api/v1/simulations/stress/compare", body, 200);

        int baseLast = res.path("baseline").path("lastYear").asInt();
        int cmpLast = res.path("comparison").path("lastYear").asInt();
        assertThat(cmpLast).isGreaterThan(baseLast);
        var lastRow = res.path("years").get(res.path("years").size() - 1);
        assertThat(lastRow.path("year").asInt()).isEqualTo(cmpLast);
        assertThat(lastRow.has("baseline")).isFalse();
        assertThat(lastRow.has("comparison")).isTrue();
    }

    @Test
    void historicalStressCaseWithStartYearRunsSingleCohort() throws Exception {
        var body = """
                {
                  "plan": %s,
                  "cases": [{"_type": "HISTORICAL", "from": "START", "startYear": 1966}]
                }
                """.formatted(BASE_PLAN);

        var res = postJson("/api/v1/simulations/stress", body, 200);

        assertThat(res.path("cases")).hasSize(1);
        var history = res.path("cases").get(0).path("history");
        assertThat(history.path("startYears").asInt()).isEqualTo(1);
        assertThat(history.path("worstStartYear").asInt()).isEqualTo(1966);
    }

    @Test
    void optimizationProjectAndCompareApplyChoices() throws Exception {
        var projectBody = """
                {
                  "plan": %s,
                  "choices": [
                    {"_type": "CPP_START_AGE", "personId": "p1", "ages": [64]}
                  ]
                }
                """.formatted(BASE_PLAN);

        var projected = postJson("/api/v1/optimizations/project", projectBody, 200);
        assertThat(projected
                        .path("summary")
                        .path("totals")
                        .path("real")
                        .path("governmentPensions")
                        .path("cpp")
                        .path("total")
                        .decimalValue())
                .isPositive();

        var compareBody = """
                {
                  "plan": %s,
                  "baselineChoices": [],
                  "comparisonChoices": [
                    {"_type": "CPP_START_AGE", "personId": "p1", "ages": [64]}
                  ]
                }
                """.formatted(BASE_PLAN);

        var compared = postJson("/api/v1/optimizations/compare", compareBody, 200);
        assertThat(compared.path("fundingStatus").asString()).isEqualTo("BOTH_FUNDED");
        assertThat(compared.path("deltas")
                        .path("real")
                        .path("cpp")
                        .path("amount")
                        .decimalValue())
                .isPositive();
        assertThat(compared.path("deltas")
                        .path("real")
                        .path("cpp")
                        .path("direction")
                        .asString())
                .isEqualTo("FAVOURABLE");
    }

    @Test
    void optimizationProjectRejectsMultipleValuesInChoice() throws Exception {
        var body = """
                {
                  "plan": %s,
                  "choices": [
                    {"_type": "CPP_START_AGE", "personId": "p1", "ages": [64, 65]}
                  ]
                }
                """.formatted(BASE_PLAN);

        var res = postJson("/api/v1/optimizations/project", body, 400);
        assertThat(res.path("errors").get(0).path("field").asString()).isEqualTo("choices[0]");
    }

    @Test
    void compareReportsValidationErrorsFromBothSidesTogether() throws Exception {
        var body = """
                {"baseline": {"startDate": "2026-01-01"}, "comparison": {"startDate": "2026-01-01"}}
                """;

        var res = postJson("/api/v1/projections/compare", body, 400);
        var fields = new java.util.ArrayList<String>();
        res.path("errors").forEach(e -> fields.add(e.path("field").asString()));
        assertThat(fields).anyMatch(f -> f.startsWith("baseline."));
        assertThat(fields).anyMatch(f -> f.startsWith("comparison."));
    }

    @Test
    void optimizationRejectsOutOfRangeHistoricalStartYearInStressCases() throws Exception {
        var body = """
                {
                  "plan": %s,
                  "stressCases": [{"_type": "HISTORICAL", "from": "START", "startYear": 1800}]
                }
                """.formatted(BASE_PLAN);

        var res = postJson("/api/v1/optimizations", body, 400);
        assertThat(res.path("errors").get(0).path("field").asString()).isEqualTo("stressCases[0].startYear");
    }

    @Test
    void compareReconcilesFinalCumulativeTaxWithLifetimeTax() throws Exception {
        var body = """
                {"baseline": %s, "comparison": %s}
                """.formatted(BASE_PLAN, HIGHER_RETURN_PLAN);

        var res = postJson("/api/v1/projections/compare", body, 200);
        var lastYear = res.path("years").get(res.path("years").size() - 1);
        assertThat(lastYear.path("baseline").path("real").path("cumulativeTax").decimalValue())
                .isEqualByComparingTo(res.path("baseline")
                        .path("amounts")
                        .path("real")
                        .path("lifetimeTax")
                        .decimalValue());
        assertThat(lastYear.path("comparison")
                        .path("real")
                        .path("cumulativeTax")
                        .decimalValue())
                .isEqualByComparingTo(res.path("comparison")
                        .path("amounts")
                        .path("real")
                        .path("lifetimeTax")
                        .decimalValue());
    }

    @Test
    void compareReportsUnfundedBaselineWhenHouseholdHasShortfall() throws Exception {
        String unfundedPlan = BASE_PLAN.replace("\"value\": 30000", "\"value\": 500000");
        var body = """
                {"baseline": %s, "comparison": %s}
                """.formatted(unfundedPlan, HIGHER_RETURN_PLAN);

        var res = postJson("/api/v1/projections/compare", body, 200);
        assertThat(res.path("baseline").path("funded").asBoolean()).isFalse();
        assertThat(res.path("baseline").path("firstShortfallYear").isNull()).isFalse();
        assertThat(res.path("comparison").path("funded").asBoolean()).isTrue();
        assertThat(res.path("fundingStatus").asString()).isEqualTo("COMPARISON_FUNDED");
    }

    private JsonNode postJson(String path, String body, int expectedStatus) throws Exception {
        var result = mvc.perform(
                        post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn()
                .getResponse();
        assertThat(result.getStatus())
                .as("POST %s -> %s", path, result.getContentAsString())
                .isEqualTo(expectedStatus);
        return mapper.readTree(result.getContentAsString());
    }
}
