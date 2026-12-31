package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Json;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The personal tax engine on T1 lines 12100 to 13000, which TaxTips.ca takes as one other income: each case in
 * t1-lines-2026-on.json is worked by hand there, and each amount it expects must agree within $1.
 */
class T1LinesVerificationTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path CASES = Path.of("src/test/resources/t1-lines-2026-on.json");
    private static final double DOLLAR = 1.0;

    static Stream<String> cases() {
        return JSON.readTree(CASES.toFile())
                .get("cases")
                .valueStream()
                .map(c -> c.get("name").asString());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void matchesHandWorking(String name) {
        JsonNode c = JSON.readTree(CASES.toFile())
                .get("cases")
                .valueStream()
                .filter(x -> x.get("name").asString().equals(name))
                .findFirst()
                .orElseThrow();
        JsonNode tax = JSON.valueToTree(PersonalTaxEngineTestUtils.calculate(
                        JSON.treeToValue(c.get("request"), PersonalTaxRequest.class)))
                .get("people")
                .get("p1")
                .get("tax");
        c.get("expected")
                .propertyStream()
                .forEach(entry -> assertThat(tax.at("/" + entry.getKey()).asDouble())
                        .as(entry.getKey())
                        .isCloseTo(entry.getValue().asDouble(), within(DOLLAR)));
    }
}
