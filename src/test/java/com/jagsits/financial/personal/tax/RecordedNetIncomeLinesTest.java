package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Every return a recorded personal-tax response writes adds up as the T1 does: line 23600 is line 23400 less line
 * 23500, and line 26000 is line 23600 less line 25700, each at least nil. A return recorded before lines 23400 and
 * 25700 were written is skipped (counted, so re-recording makes the check bite).
 */
class RecordedNetIncomeLinesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/personal-tax");

    @Test
    void everyRecordedReturnsNetAndTaxableIncomeAddUp() throws IOException {
        var returns = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        var wrong = new ArrayList<String>();
        try (Stream<Path> files = Files.walk(SCENARIOS)) {
            for (var file : files.filter(f -> f.endsWith("response.json")).toList()) {
                visit(Json.mapper().readTree(Files.readString(file)), file.toString(), returns, skipped, wrong);
            }
        }

        assertThat(returns).isNotEmpty();
        assertThat(wrong)
                .as(
                        "of %d returns checked (%d recorded without lines 23400 and 25700 skipped)",
                        returns.size(), skipped.size())
                .isEmpty();
    }

    private static void visit(
            JsonNode node, String where, List<String> returns, List<String> skipped, List<String> wrong) {
        if (node.isObject()) {
            if (node.has("netIncome") && node.has("taxableIncome") && node.has("oasRecovery")) {
                if (node.has("netIncomeBeforeAdjustments") && node.has("taxableIncomeDeductions")) {
                    returns.add(where);
                    var net = amount(node, "netIncomeBeforeAdjustments")
                            .subtract(amount(node, "oasRecovery"))
                            .max(BigDecimal.ZERO);
                    var taxable = amount(node, "netIncome")
                            .subtract(amount(node, "taxableIncomeDeductions"))
                            .max(BigDecimal.ZERO);
                    if (net.compareTo(amount(node, "netIncome")) != 0
                            || taxable.compareTo(amount(node, "taxableIncome")) != 0) {
                        wrong.add(where);
                    }
                } else {
                    skipped.add(where);
                }
            }
            node.properties().forEach(e -> visit(e.getValue(), where + "/" + e.getKey(), returns, skipped, wrong));
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                visit(node.get(i), where + "[" + i + "]", returns, skipped, wrong);
            }
        }
    }

    private static BigDecimal amount(JsonNode node, String field) {
        return node.get(field).decimalValue();
    }
}
