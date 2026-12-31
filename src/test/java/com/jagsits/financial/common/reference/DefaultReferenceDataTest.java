package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import lombok.Builder;
import lombok.Value;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.JsonNode;

/** Reading is strict: a field a file leaves out fails at load, and a null is read only where it's written out. */
class DefaultReferenceDataTest implements WithAssertions {

    private static final ReferenceTable TABLE = ReferenceTable.of(ReferenceTable.Type.TFSA, Jurisdiction.FEDERAL);

    private final ReferenceData reference = new DefaultReferenceData(new PathMatchingResourcePatternResolver());

    @Test
    void readsAFileWithEveryField() {
        var file =
                reference.read(TABLE, "test/strict/complete.json", Tiered.class).file();
        assertThat(file.getLimit()).isEqualTo(Money.of(5000));
        assertThat(file.getMinimumAge()).isEqualTo(18);
        assertThat(file.getUpTo()).isNull();
    }

    @Test
    void rejectsAMissingField() {
        assertThatThrownBy(() -> reference.read(TABLE, "test/strict/missing-age.json", Tiered.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("missing-age.json")
                .cause()
                .hasMessageContaining("Missing creator property 'minimumAge'");
    }

    @Test
    void rejectsANullPrimitive() {
        assertThatThrownBy(() -> reference.read(TABLE, "test/strict/null-age.json", Tiered.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("null-age.json")
                .cause()
                .hasMessageContaining("Cannot map `null` into type `int`");
    }

    @Test
    void rejectsAnUnknownStatus() {
        assertThatThrownBy(() -> reference.read(TABLE, "test/strict/unknown-status.json", Tiered.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unknown-status.json");
    }

    @Test
    void readsOnlyTheFilesNamedForAYear() {
        assertThat(reference
                        .byYear(TABLE, "test/by-year/{year}.json", Tiered.class)
                        .years())
                .containsExactly(Year.of(2026));
    }

    @Test
    void freezesCollectionsAndMapsOnLoad() {
        var file = reference
                .read(TABLE, "test/strict/collections.json", WithCollections.class)
                .file();
        assertThatThrownBy(() -> file.getSources().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getList().add(Money.ZERO)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getCollection().add(Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getSet().add("c")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getSequencedSet().add("c")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getSequencedSet()).containsExactly("b", "a");
        assertThatThrownBy(() -> file.getSortedSet().add("c")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getSortedSet()).containsExactly("a", "b");
        assertThatThrownBy(() -> file.getNavigableSet().add("b")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getNavigableSet()).containsExactly("a", "c");
        assertThatThrownBy(() -> file.getEnumSet().add(ReferenceTable.Status.CONFLICT))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getMap().put("third", Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getMap().keySet()).containsExactly("first", "second");
        assertThatThrownBy(() -> file.getSequencedMap().put("third", Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getSequencedMap().keySet()).containsExactly("second", "first");
        assertThatThrownBy(() -> file.getSortedMap().put(Year.of(2027), List.of()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getSortedMap().keySet()).containsExactly(Year.of(2025), Year.of(2026));
        assertThatThrownBy(() -> file.getSortedMap().get(Year.of(2026)).add(Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getNavigableMap().put(Year.of(2027), Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getNavigableMap().keySet()).containsExactly(Year.of(2025), Year.of(2026));
        assertThatThrownBy(() -> file.getEnumMap().put(ReferenceTable.Status.CONFLICT, Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getEmptyList().add(Money.ZERO)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> file.getEmptyMap().put("a", Money.ZERO))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(file.getNullableList()).isNull();
        assertThat(file.getNullableMap()).isNull();
    }

    @Value
    @Builder
    static class WithCollections implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        List<Money> list;
        Collection<Money> collection;
        Set<String> set;
        SequencedSet<String> sequencedSet;
        SortedSet<String> sortedSet;
        NavigableSet<String> navigableSet;
        Set<ReferenceTable.Status> enumSet;
        Map<String, Money> map;
        SequencedMap<String, Money> sequencedMap;
        SortedMap<Year, List<Money>> sortedMap;
        NavigableMap<Year, Money> navigableMap;
        Map<ReferenceTable.Status, Money> enumMap;
        List<Money> emptyList;
        Map<String, Money> emptyMap;

        @Nullable
        List<Money> nullableList;

        @Nullable
        Map<String, Money> nullableMap;
    }

    @Value
    @Builder
    static class Tiered implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Money limit;
        int minimumAge;

        @Nullable
        Money upTo;
    }
}
