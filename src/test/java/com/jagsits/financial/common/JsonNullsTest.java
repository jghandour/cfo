package com.jagsits.financial.common;

import com.jagsits.financial.corporate.tax.Opening;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A written null is a field left out: a builder's preset default stands, and a field with none stays null. */
class JsonNullsTest implements WithAssertions {

    @Test
    void aNullInANestedRequestStandsForTheDefault() {
        var opening = Json.mapper().readValue("{\"eligibleDividendsPaid\": null, \"notional\": null}", Opening.class);
        assertThat(opening).isEqualTo(Opening.builder().build());
    }

    @Test
    void aFieldWithNoDefaultStaysNull() {
        var opening = Json.mapper().readValue("{\"taxableIncome\": null}", Opening.class);
        assertThat(opening.findTaxableIncome()).isEmpty();
    }

    @Test
    void everyAmountIsWrittenWhateverItsValueAndOnlyNullsAndEmptiesAreLeftOut() {
        var written = Json.mapper()
                .writeValueAsString(java.util.Map.of(
                        "amounts", java.util.Map.of("money", Money.ZERO, "rate", Rate.ZERO, "factor", Factor.ZERO)));
        assertThat(written).contains("\"money\":0", "\"rate\":0", "\"factor\":0");
        assertThat(Json.mapper().writeValueAsString(java.util.Map.of("none", java.util.List.of(), "text", "")))
                .isEqualTo("{}");
    }
}
