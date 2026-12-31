package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** Which published year a projection year uses; only 2026 is published today, so scenarios can't reach these rules. */
class ByYearTest implements WithAssertions {

    private final ByYear<String> tables = ByYear.of(Map.of(Year.of(2025), "2025 table", Year.of(2027), "2027 table"));

    @Test
    void aPublishedYearUsesItsOwnTable() {
        assertThat(tables.forYear(Year.of(2027))).isEqualTo("2027 table");
        assertThat(tables.yearFor(Year.of(2025))).isEqualTo(Year.of(2025));
    }

    @Test
    void anUnpublishedYearUsesTheLatestBeforeIt() {
        assertThat(tables.yearFor(Year.of(2026))).isEqualTo(Year.of(2025));
        assertThat(tables.forYear(Year.of(2040))).isEqualTo("2027 table");
    }

    @Test
    void aYearBeforeTheFirstUsesTheFirst() {
        assertThat(tables.yearFor(Year.of(2020))).isEqualTo(Year.of(2025));
    }

    @Test
    void filesPublishedTogetherMustHaveTheSameYears() {
        var federal = ByYear.of(Map.of(Year.of(2026), "federal", Year.of(2027), "federal"));
        var ontario = ByYear.of(Map.of(Year.of(2026), "on"));
        assertThatIllegalStateException()
                .isThrownBy(() -> ByYear.requireSameYears("tax/personal", federal, ontario))
                .withMessageContaining("tax/personal");
        assertThat(federal.zip(ByYear.of(Map.of(Year.of(2026), "on", Year.of(2027), "on")), (f, o) -> f + "+" + o)
                        .forYear(Year.of(2027)))
                .isEqualTo("federal+on");
    }

    @Test
    void aYearReportsThePublishedTablesItReads() {
        var federal = ByYear.published(
                ReferenceTable.of(ReferenceTable.Type.PERSONAL_TAX, Jurisdiction.FEDERAL),
                Map.of(
                        Year.of(2025),
                        new File(ReferenceTable.Status.VERIFIED),
                        Year.of(2027),
                        new File(ReferenceTable.Status.PARTIAL)));
        var ontario = ByYear.published(
                ReferenceTable.of(ReferenceTable.Type.PERSONAL_TAX, Province.ON),
                Map.of(
                        Year.of(2025),
                        new File(ReferenceTable.Status.VERIFIED),
                        Year.of(2027),
                        new File(ReferenceTable.Status.VERIFIED)));
        assertThat(federal.zip(ontario, (f, _) -> f).used(Year.of(2026)).tables())
                .containsExactlyInAnyOrder(
                        table(Jurisdiction.FEDERAL, 2025, ReferenceTable.Status.VERIFIED, 2026),
                        table(Province.ON, 2025, ReferenceTable.Status.VERIFIED, 2026));
        assertThat(federal.map(f -> f.status).used(Year.of(2040)).tables())
                .containsExactly(table(Jurisdiction.FEDERAL, 2027, ReferenceTable.Status.PARTIAL, 2040));
        assertThat(federal.used(Year.of(2040)).tables())
                .extracting(PublishedTable::estimatedFor)
                .containsExactly(Set.of(Year.of(2040)));
        assertThat(federal.used(Year.of(2024)).tables())
                .extracting(PublishedTable::estimatedFor)
                .containsExactly(Set.of(Year.of(2024)));
        assertThat(federal.used(Year.of(2027)).tables())
                .extracting(PublishedTable::estimatedFor)
                .containsExactly(Set.of());
        assertThat(federal.used(Year.of(2026))
                        .plus(federal.used(Year.of(2028)))
                        .plus(federal.used(Year.of(2025)))
                        .tables())
                .extracting(PublishedTable::year, PublishedTable::estimatedFor)
                .containsExactlyInAnyOrder(
                        tuple(Year.of(2025), Set.of(Year.of(2026))), tuple(Year.of(2027), Set.of(Year.of(2028))));
        assertThat(tables.used(Year.of(2026))).isEqualTo(TablesUsed.NONE);
    }

    private static PublishedTable table(
            Jurisdiction jurisdiction, int year, ReferenceTable.Status status, int estimatedFor) {
        return PublishedTable.builder()
                .type(ReferenceTable.Type.PERSONAL_TAX)
                .jurisdiction(jurisdiction)
                .year(Year.of(year))
                .status(status)
                .estimatedFor(Set.of(Year.of(estimatedFor)))
                .build();
    }

    @NullMarked
    private record File(ReferenceTable.Status status) implements ReferenceFile {

        @Override
        public ReferenceTable.Status getStatus() {
            return status;
        }

        @Override
        public List<Source> getSources() {
            return List.of();
        }

        @Override
        public JsonNode getNotes() {
            return JsonNodeFactory.instance.objectNode();
        }
    }
}
