package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A property of the corporations' year rounds with a corporate beneficiary (docs/architecture.md, The CDA in step): a
 * payer paying its trust on many days, the trust paying HoldCo, a beneficiary short of
 * nothing, the plan's corporations in either order. HoldCo's receipts are the T3's payouts to it, its Schedule 3 the
 * dividends designated to it, every year settled, and the order of the corporations changes nothing. Drawn from a fixed
 * seed, so a failure is the same case each run.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class CorporateBeneficiaryRoundsTest implements WithAssertions {

    private static final int CASES = 6;

    @Autowired
    ProjectionEngine engine;

    @Autowired
    JsonMapper json;

    static Stream<Long> seeds() {
        return IntStream.range(0, CASES).mapToObj(i -> 7_919L * (i + 1));
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void theBeneficiarysReceiptsAreTheTrustsPayoutsToItInEitherOrder(long seed) throws IOException {
        var random = new Random(seed);
        var request = plan(random);
        var reversed = request.deepCopy();
        var corporations = (ArrayNode) reversed.path("corporations");
        var first = corporations.remove(0);
        corporations.add(first);

        var response = project(request);
        var other = project(reversed);

        for (var year : response.path("years")) {
            var holdco = year.path("corporations").path("holdco").path("nominal");
            BigDecimal designated = BigDecimal.ZERO;
            for (var slip : year.path("trusts")
                    .values()
                    .iterator()
                    .next()
                    .path("nominal")
                    .path("tax")
                    .path("slips")) {
                if ("holdco".equals(slip.path("recipientId").asString(""))) {
                    designated = designated
                            .add(slip.path("eligibleDividends").decimalValue())
                            .add(slip.path("nonEligibleDividends").decimalValue());
                }
            }
            BigDecimal received = BigDecimal.ZERO;
            for (var flow : year.path("trace").path("corporations").path("holdco")) {
                if ("FromTrust".equals(flow.path("_type").asString(""))) {
                    received = received.add(flow.path("amount").decimalValue());
                }
            }
            assertThat(received).as("%s: HoldCo's receipts", year.path("year")).isEqualByComparingTo(designated);
            assertThat(holdco.path("dividendsReceived").path("total").decimalValue())
                    .as("%s: HoldCo's dividends received", year.path("year"))
                    .isEqualByComparingTo(designated);
        }
        var unsettled = new ArrayList<String>();
        response.path("warnings").forEach(w -> {
            var code = w.path("nominal").path("code").asString("");
            if (code.contains("SETTLED")) {
                unsettled.add(code);
            }
        });
        assertThat(unsettled).isEmpty();
        // The figures the rounds decide; Schedule 23's business limit, which neither needs, goes by the request's
        // order.
        assertThat(figures(other)).isEqualTo(figures(response));
    }

    private static List<String> figures(JsonNode response) {
        var figures = new ArrayList<String>();
        for (var year : response.path("years")) {
            for (var id : List.of("opco", "holdco")) {
                var c = year.path("corporations").path(id).path("nominal");
                for (var field : List.of("cash", "netAssets", "dividendsReceived", "dividendsPaid")) {
                    figures.add(year.path("year") + " " + id + " " + field + " " + c.path(field));
                }
                for (var field : List.of("taxableIncome", "partIVTax", "totalTax", "netTax", "nonEligibleRdtoh")) {
                    figures.add(year.path("year") + " " + id + " " + field + " "
                            + c.path("tax").path(field));
                }
            }
            figures.add(year.path("year") + " trust " + year.path("trusts"));
            figures.add(
                    year.path("year") + " household " + year.path("household").path("nominal"));
        }
        return figures;
    }

    private JsonNode project(ObjectNode request) {
        var projectionRequest = json.treeToValue(request, ProjectionRequest.class);
        return Json.mapper().valueToTree(engine.project(projectionRequest, true));
    }

    /**
     * family-trust-corporate-beneficiary's plan, OpCo paying the trust a non-eligible dividend on each of a few to a
     * dozen days of 2026, its NERDTOH at the start any amount up to $30,000.
     */
    private static ObjectNode plan(Random random) throws IOException {
        var dir = ProjectionScenarios.ROOT.resolve("corporations/family-trust-corporate-beneficiary");
        var request = (ObjectNode) Json.mapper().readTree(Files.readString(dir.resolve("request.json")));
        var opco = (ObjectNode) request.path("corporations").path(0);
        ((ObjectNode) opco.path("opening").path("notional")).put("nonEligibleRdtoh", random.nextInt(30_001));
        var days = new TreeSet<LocalDate>();
        int count = 1 + random.nextInt(12);
        while (days.size() < count) {
            days.add(LocalDate.parse("2026-01-01").plusDays(random.nextInt(365)));
        }
        var dividends = opco.putArray("dividends");
        List<LocalDate> ordered = List.copyOf(days);
        for (int i = 0; i < ordered.size(); i++) {
            var dividend = dividends.addObject();
            dividend.put("id", "to-trust-" + i);
            dividend.put("name", "To the trust " + i);
            dividend.put("shareClassId", "common");
            dividend.putObject("amount").put("_type", "FIXED").put("value", 100 * (10 + random.nextInt(150)));
            dividend.put("type", "NON_ELIGIBLE");
            dividend.put("frequency", "SINGLE");
            dividend.putObject("starts")
                    .put("_type", "DATE")
                    .put("date", ordered.get(i).toString());
        }
        return request;
    }
}
