package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * GET /api/v1/plan-amounts (not reachable through the POST scenarios): every request field holding a plan amount, with
 * the types it allows, found in the request's types. Update it when a field or a type is added.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
@Tag("contract")
class PlanAmountsTest implements WithAssertions {

    @Autowired
    MockMvc mvc;

    @Test
    void everyFieldAndItsTypes() throws Exception {
        var body = mvc.perform(get("/api/v1/plan-amounts"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThatJson(body).node("fields").isEqualTo("""
                {
                  "accounts[].realizeGains.amount": ["FIXED", "UNREALIZED_GAINS"],
                  "budget.expenses[].amount": ["FIXED", "BALANCE"],
                  "budget.transfers[].amount": ["FIXED", "TFSA_DOLLAR_LIMIT", "TFSA_ROOM", "FHSA_ROOM", "CESG_MAXIMUM",
                          "CHILD_BENEFITS", "RRSP_ROOM", "RRSP_NEW_ROOM", "BALANCE", "RRIF_MINIMUM", "LIF_MINIMUM",
                          "LIF_MAXIMUM"],
                  "businesses[].businessIncome.amount": ["FIXED"],
                  "businesses[].runningCosts[].amount": ["FIXED"],
                  "corporations[].accounts[].realizeGains.amount": ["FIXED", "UNREALIZED_GAINS"],
                  "corporations[].businessIncome.amount": ["FIXED"],
                  "corporations[].dividends[].amount": ["FIXED", "CAPITAL_DIVIDEND_ACCOUNT", "GENERAL_RATE_INCOME_POOL", "ERDTOH",
                          "NERDTOH"],
                  "corporations[].runningCosts[].amount": ["FIXED"],
                  "drawdown.gisCeiling.ceiling": ["GIS_THRESHOLD", "FIXED"],
                  "drawdown.incomeTargets[].ceiling": ["FIXED", "OAS_RECOVERY_THRESHOLD", "FEDERAL_BRACKET",
                          "PROVINCIAL_BRACKET"],
                  "drawdown.incomeTargets[].floor": ["FIXED", "OAS_RECOVERY_THRESHOLD", "FEDERAL_BRACKET", "PROVINCIAL_BRACKET"],
                  "drawdown.rrspDeductions[].floor": ["FIXED", "OAS_RECOVERY_THRESHOLD", "FEDERAL_BRACKET", "PROVINCIAL_BRACKET"],
                  "incomes[].amount": ["FIXED", "YMPE", "YAMPE", "MOST_RRSP_ROOM"]
                }""");
        assertThatJson(body)
                .inPath("$.types[*]._type")
                .isArray()
                .containsExactly(
                        "FIXED",
                        "TFSA_DOLLAR_LIMIT",
                        "TFSA_ROOM",
                        "FHSA_ROOM",
                        "CESG_MAXIMUM",
                        "CHILD_BENEFITS",
                        "RRSP_ROOM",
                        "RRSP_NEW_ROOM",
                        "YMPE",
                        "YAMPE",
                        "MOST_RRSP_ROOM",
                        "OAS_RECOVERY_THRESHOLD",
                        "GIS_THRESHOLD",
                        "FEDERAL_BRACKET",
                        "PROVINCIAL_BRACKET",
                        "BALANCE",
                        "RRIF_MINIMUM",
                        "LIF_MINIMUM",
                        "LIF_MAXIMUM",
                        "UNREALIZED_GAINS",
                        "CAPITAL_DIVIDEND_ACCOUNT",
                        "GENERAL_RATE_INCOME_POOL",
                        "ERDTOH",
                        "NERDTOH");
    }
}
