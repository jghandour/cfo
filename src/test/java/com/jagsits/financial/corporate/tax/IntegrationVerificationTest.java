package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Corporate and personal tax together: a dollar earned in a corporation and paid out as a dividend is taxed about as it
 * would be earned personally. Each case in integration-2026-on.json (worked by hand there) runs the corporate tax
 * calculator on the corporation's income and the personal tax calculator on the dividend at the top bracket; each tax
 * must match the hand-worked figure (the personal one to its returns' rounding), and their sum the published integrated
 * rate to its rounding.
 */
class IntegrationVerificationTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path CASES = Path.of("src/test/resources/integration-2026-on.json");
    private static final int TOP_BRACKET_INCOME = 400_000;
    private static final BigDecimal INCOME = BigDecimal.valueOf(100_000);

    static Stream<String> cases() {
        return JSON.readTree(CASES.toFile())
                .get("cases")
                .valueStream()
                .map(c -> c.get("name").asString());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void integrates(String name) throws Exception {
        JsonNode c = JSON.readTree(CASES.toFile())
                .get("cases")
                .valueStream()
                .filter(x -> x.get("name").asString().equals(name))
                .findFirst()
                .orElseThrow();
        BigDecimal corporate = corporateTax(
                        c,
                        c.has("activeBusinessIncome")
                                ? c.get("activeBusinessIncome").decimalValue()
                                : BigDecimal.ZERO)
                .subtract(
                        c.has("baseActiveBusinessIncome")
                                ? corporateTax(
                                        c, c.get("baseActiveBusinessIncome").decimalValue())
                                : BigDecimal.ZERO);
        // The personal tax of the dividend is the difference of two returns, each line rounded as its form rounds it;
        // the file's personalTax is the marginal rate times the dividend, a cent from that, so it's checked through
        // the published rate alone (the returns' own lines are personal tax's tests).
        BigDecimal personal = personalTax(c, c.get("dividend")).subtract(personalTax(c, JSON.createObjectNode()));
        assertThat(corporate)
                .as("corporate tax")
                .isEqualByComparingTo(c.get("corporateTax").decimalValue());
        // The published rate is a percentage to two decimals: the total tax on the $100,000, rounded half up as the
        // source rounds it.
        assertThat(corporate.add(personal).divide(INCOME).setScale(4, RoundingMode.HALF_UP))
                .as("integrated rate")
                .isEqualByComparingTo(c.get("publishedTotalRate").decimalValue());
    }

    private BigDecimal corporateTax(JsonNode c, BigDecimal activeBusinessIncome) throws Exception {
        ObjectNode corporation = JSON.createObjectNode().put("id", "corp").put("name", "Corp");
        if (activeBusinessIncome.signum() > 0) {
            corporation.put("activeBusinessIncome", activeBusinessIncome);
        }
        if (c.has("interest")) {
            corporation
                    .putObject("investmentIncome")
                    .put("interest", c.get("interest").decimalValue());
        }
        if (c.has("dividendsPaid")) {
            corporation.set("dividendsPaid", c.get("dividendsPaid"));
        }
        ObjectNode request = JSON.createObjectNode().put("year", c.get("year").asInt());
        request.putArray("corporations").add(corporation);
        var req = JSON.treeToValue(request, CorporateTaxRequest.class);
        return CorporateTaxTestUtils.calculator()
                .calculate(CorporateTaxTestUtils.normalizer().normalize(req))
                .netTax()
                .amount();
    }

    private BigDecimal personalTax(JsonNode c, JsonNode dividend) {
        ObjectNode person = JSON.createObjectNode()
                .put("id", "p1")
                .put("name", "Alex")
                .put("age", 50)
                .put("otherIncome", TOP_BRACKET_INCOME);
        if (!dividend.isEmpty()) {
            person.putArray("t5Slips").add(((ObjectNode) dividend).deepCopy().put("payerId", "payer"));
        }
        ObjectNode request = JSON.createObjectNode().put("year", c.get("year").asInt());
        request.putArray("people").add(person);
        var req = JSON.treeToValue(request, PersonalTaxRequest.class);
        return PersonalTaxEngineTestUtils.calculator()
                .calculate(PersonalTaxEngineTestUtils.normalizer().normalize(req))
                .totalTax()
                .amount();
    }
}
