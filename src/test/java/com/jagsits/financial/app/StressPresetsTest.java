package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The presets as reference/planning/stress-cases.json defines them, in StressPreset's order: what the plan page shows
 * and copies into a plan's own cases.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class StressPresetsTest implements WithAssertions {

    @Autowired
    MockMvc mvc;

    @Test
    void eachPresetAsTheCaseItRuns() throws Exception {
        String body = mvc.perform(get("/api/v1/simulations/stress/presets"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThatJson(body).isEqualTo("""
                {"presets": [
                  {"preset": "CRASH_AT_RETIREMENT", "stressCase": {"_type": "MARKET", "from": "RETIREMENT",
                    "path": [{"years": 1, "excessReturnRate": -0.3}, {"years": 1, "excessReturnRate": -0.15}]}},
                  {"preset": "CRASH_NOW", "stressCase": {"_type": "MARKET", "from": "START",
                    "path": [{"years": 1, "excessReturnRate": -0.3}, {"years": 1, "excessReturnRate": -0.15}]}},
                  {"preset": "LOST_DECADE", "stressCase": {"_type": "MARKET", "from": "RETIREMENT",
                    "path": [{"years": 10, "excessReturnRate": -0.04}]}},
                  {"preset": "HIGH_INFLATION", "stressCase": {"_type": "MARKET", "from": "RETIREMENT",
                    "path": [{"years": 10, "inflationRate": 0.06}]}},
                  {"preset": "STAGFLATION", "stressCase": {"_type": "MARKET", "from": "RETIREMENT",
                    "path": [{"years": 10, "inflationRate": 0.06, "excessReturnRate": -0.04}]}},
                  {"preset": "HISTORICAL", "stressCase": {"_type": "HISTORICAL", "from": "RETIREMENT"}},
                  {"preset": "LONGEVITY", "stressCase": {"_type": "LONGER_LIFE", "age": 100}},
                  {"preset": "EARLY_DEATH", "stressCase": {"_type": "EARLY_DEATH", "yearsAfterRetirement": 5}},
                  {"preset": "CAPITAL_GAINS_TWO_THIRDS", "stressCase": {"_type": "TAX_RULES", "changes": [
                    {"_type": "CAPITAL_GAINS_INCLUSION", "yearsAfterStart": 1, "rate": 0.666667, "lowerRateUpTo": 250000,
                     "lowerRate": 0.5}]}}
                ]}""");
    }
}
