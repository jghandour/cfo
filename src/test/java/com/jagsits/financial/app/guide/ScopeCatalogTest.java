package com.jagsits.financial.app.guide;

import java.math.BigDecimal;
import java.time.Year;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Unit tests for structured Scope rendering in {@link DefaultGuide} and {@link ScopeCatalog}. */
class ScopeCatalogTest implements WithAssertions {

    private static final ReferenceFigures NO_FIGURES = new ReferenceFigures() {
        @Override
        public BigDecimal value(String file, String path) {
            return BigDecimal.ZERO;
        }

        @Override
        public BigDecimal value(String file, String path, Year year) {
            return BigDecimal.ZERO;
        }

        @Override
        public Set<Year> years(String file) {
            return Set.of();
        }
    };

    private static final String GUIDE_MD = """
            ---
            title: Probate
            order: 1
            operations:
              - estate-probate
              - estate-probate-years
            ---

            Calculates probate tax.
            """;

    @Test
    void rendersStructuredScopeInMarkdownAndHtmlWhenEntriesPresent() {
        var scopeJson = """
                {
                  "slug": "estate-probate",
                  "entries": [
                    {
                      "id": "probate-chattel-lien",
                      "status": "OUT_OF_SCOPE",
                      "provisions": [],
                      "formLines": [],
                      "unwiredFields": [],
                      "enforcement": "NO_FIELD",
                      "validator": null,
                      "roadmap": null,
                      "behavior": "Only real-property `encumbrances` (< $1 & > $0) are deducted",
                      "reason": "Chattel liens are rare in household estates."
                    },
                    {
                      "id": "probate-other-provinces",
                      "status": "DEFERRED",
                      "provisions": [],
                      "formLines": [],
                      "unwiredFields": [],
                      "enforcement": "REFUSED_BY_VALIDATION",
                      "validator": "com.jagsits.financial.estate.ProbateCalculator",
                      "roadmap": "Other provinces",
                      "behavior": "Non-Ontario provinces are refused with 400.",
                      "reason": "Ontario rules are implemented first."
                    }
                  ]
                }
                """;
        var guide = new DefaultGuide(
                () -> Map.of("file:///guide/estate/probate.md", GUIDE_MD),
                () -> Map.of("file:///scope/estate-probate.json", scopeJson),
                NO_FIGURES);
        var section = guide.section("estate", "probate").orElseThrow();

        var md = guide.markdown(section);
        assertThat(md)
                .contains("## Scope")
                .contains(
                        "**probate-chattel-lien** (Out of scope): Only real-property `encumbrances` (< $1 & > $0) are deducted.")
                .contains("**probate-other-provinces** (Deferred): Non-Ontario provinces are refused with 400.")
                .contains("(Roadmap: Other provinces.)");

        var html = guide.html(section);
        assertThat(html)
                .contains("<details class=\"guide-scope\">")
                .contains("<summary>What's not covered (2)</summary>")
                .contains(
                        "Only real-property <code>encumbrances</code> (&lt; $1 &amp; &gt; $0) are deducted. Chattel liens are rare in household estates.")
                .contains("<em>Not yet supported:</em> Non-Ontario provinces are refused with 400.")
                .doesNotContain("`encumbrances`")
                .doesNotContain("probate-chattel-lien")
                .doesNotContain("probate-other-provinces")
                .doesNotContain("Roadmap:");
    }

    @Test
    void omitsScopeSectionWhenEntriesAreEmpty() {
        var emptyScopeJson = """
                {
                  "slug": "estate-probate",
                  "entries": []
                }
                """;
        var guide = new DefaultGuide(
                () -> Map.of("file:///guide/estate/probate.md", GUIDE_MD),
                () -> Map.of("file:///scope/estate-probate.json", emptyScopeJson),
                NO_FIGURES);
        var section = guide.section("estate", "probate").orElseThrow();

        assertThat(guide.markdown(section)).doesNotContain("## Scope");
        assertThat(guide.html(section)).doesNotContain("guide-scope");
    }
}
