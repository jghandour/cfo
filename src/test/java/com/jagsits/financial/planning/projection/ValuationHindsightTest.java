package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import java.math.BigDecimal;
import java.nio.file.Path;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A value at a year end knows nothing after it: a later year's loss isn't yet carried back to the years a
 * valuation's own wind-up carries its loss back to (s. 111(1)(b)); had it been, s. 111(3)(b), which orders a year's
 * losses after those of preceding years, would still have taken the wind-up year's first. The same plan, with and
 * without a loss after the year valued, values the shares the same.
 */
class ValuationHindsightTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final JsonMapper json = Json.mapper();

    /**
     * HoldCo's freeze in 2027 is valued at 2026's year end: $70,000 of cash less 2026's $2,508.33 of tax on its $10,000
     * gain, and the wind-up's fund ($20,000 at a cost of $10,000) and XEQT ($30,000 at a cost of $50,000), a $10,000
     * net loss, $5,000 allowable, carried back to 2026's $5,000 taxable: the $2,508.33 back and 2026's RDTOH with it,
     * $120,000. With the hindsight, December 2027's $10,000 loss on XEQT, carried back to 2026 first, left the wind-up
     * nothing to carry back to: $119,025 (the $1,533.33 RDTOH refunded in its place).
     */
    @Test
    void aFreezeIsValuedWithoutALaterLoss() {
        var plan = (ObjectNode) json.readTree(Path.of("src/test/resources/hindsight/freeze-before-a-loss.json")
                .toFile());
        var withLoss = plan.deepCopy();
        var sale = json.createObjectNode()
                .put("id", "december-sale")
                .put("name", "December sale")
                .put("frequency", "SINGLE")
                .put("fromAccountId", "holdco-xeqt")
                .put("toAccountId", "holdco-savings");
        sale.putObject("amount").put("_type", "FIXED").put("value", 15000);
        sale.putObject("starts").put("_type", "DATE").put("date", "2027-12-20");
        withLoss.withObject("budget").withArray("transfers").add(sale);

        BigDecimal without = freezeValue(plan);
        assertThat(without).as("the freeze's value").isEqualByComparingTo("120000");
        assertThat(freezeValue(withLoss))
                .as("the freeze's value with a loss after it")
                .isEqualByComparingTo(without);
    }

    /**
     * A December loss a January purchase makes superficial (s. 40(3.3): an identical property "acquired" in the 30
     * days after the disposition and owned at their end) isn't one at December 31: the freeze at 2026's year end
     * values HoldCo as without the purchase. December's $15,000 of XEQT at a cost of $25,000, a $10,000 loss, takes
     * off February's $10,000 gain: no 2026 tax; the wind-up's fund ($20,000 at $10,000) and XEQT ($15,000 at $25,000)
     * net nil; $50,000 + $35,000 + $20,000 + $15,000 = $120,000.
     */
    @Test
    void aFreezeIsValuedWithoutALaterSuperficialLoss() {
        var plan = (ObjectNode) json.readTree(Path.of("src/test/resources/hindsight/freeze-before-a-loss.json")
                .toFile());
        var sale = json.createObjectNode()
                .put("id", "december-sale")
                .put("name", "December sale")
                .put("frequency", "SINGLE")
                .put("fromAccountId", "holdco-xeqt")
                .put("toAccountId", "holdco-savings");
        sale.putObject("amount").put("_type", "FIXED").put("value", 15000);
        sale.putObject("starts").put("_type", "DATE").put("date", "2026-12-20");
        plan.withObject("budget").withArray("transfers").add(sale);
        var withPurchase = plan.deepCopy();
        var purchase = json.createObjectNode()
                .put("id", "january-buy")
                .put("name", "January buy")
                .put("frequency", "SINGLE")
                .put("fromAccountId", "holdco-savings")
                .put("toAccountId", "holdco-xeqt");
        purchase.putObject("amount").put("_type", "FIXED").put("value", 15000);
        purchase.putObject("starts").put("_type", "DATE").put("date", "2027-01-10");
        withPurchase.withObject("budget").withArray("transfers").add(purchase);

        BigDecimal without = freezeValue(plan);
        assertThat(without).as("the freeze's value").isEqualByComparingTo("120000");
        assertThat(freezeValue(withPurchase))
                .as("the freeze's value with a January purchase")
                .isEqualByComparingTo(without);
    }

    private BigDecimal freezeValue(JsonNode plan) {
        var response = json.valueToTree(engine.project(json.treeToValue(plan, ProjectionRequest.class), false));
        for (var year : response.path("years")) {
            var freeze =
                    year.path("corporations").path("holdco").path("nominal").path("freeze");
            if (freeze.has("value")) {
                return freeze.path("value").decimalValue();
            }
        }
        throw new AssertionError("no freeze row");
    }
}
