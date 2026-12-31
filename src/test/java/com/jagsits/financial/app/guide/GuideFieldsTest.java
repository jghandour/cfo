package com.jagsits.financial.app.guide;

import java.math.BigDecimal;
import java.time.Year;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A section's closing {@code ## Fields} list is read item by item, a wrapped item joined, its tags filled in. */
class GuideFieldsTest implements WithAssertions {

    private static final String SECTION = """
            ---
            title: "Tax"
            order: 1
            operations:
              - personal-tax
            ---

            Text.

            ### Term

            - `Not.AField`: a list outside the Fields.

            ## Fields

            - `Taxpayer.splitPension`: last year's split, from the pensioner's
              T1 line 21000.
            - `Taxpayer.limit`: at most {example $3,000}.
            """;

    @Test
    void eachItemIsKeyedBySchemaAndProperty() {
        // The sections' items hold no reference figure: one never read.
        ReferenceFigures figures = new ReferenceFigures() {
            @Override
            public BigDecimal value(String file, String path) {
                return BigDecimal.ONE;
            }

            @Override
            public BigDecimal value(String file, String path, Year year) {
                return BigDecimal.ONE;
            }

            @Override
            public Set<Year> years(String file) {
                return Set.of();
            }
        };
        var guide = new DefaultGuide(() -> Map.of("file:/guide/personal/tax.md", SECTION), figures);
        assertThat(guide.fields())
                .containsExactly(
                        Map.entry("Taxpayer.splitPension", "last year's split, from the pensioner's T1 line 21000."),
                        Map.entry("Taxpayer.limit", "at most $3,000."));
    }
}
