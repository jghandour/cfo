package com.jagsits.financial.common.testing;

import java.math.BigDecimal;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ScenarioJsonTest implements WithAssertions {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.00005");

    @Test
    void updatedPreservesKeyOrderIgnoredPathsSetOrderAndTolerance() {
        var expected = """
                {
                  "b": 10.0000,
                  "a": "old",
                  "engine": {
                    "version": "1.0",
                    "tables": ["B", "A"]
                  },
                  "empty": {}
                }
                """;
        var actual = """
                {
                  "a": "new",
                  "b": 10.00001,
                  "c": [],
                  "engine": {
                    "version": "2.0",
                    "tables": ["A", "B"]
                  },
                  "empty": {}
                }
                """;

        var merged =
                ScenarioJson.updated(expected, actual, Set.of("engine.version"), Set.of("engine.tables"), TOLERANCE);

        assertThat(merged).isEqualTo("""
                {
                  "b": 10.0000,
                  "a": "new",
                  "engine": {
                    "version": "1.0",
                    "tables": [
                      "B",
                      "A"
                    ]
                  },
                  "empty": {},
                  "c": []
                }
                """);
    }
}
