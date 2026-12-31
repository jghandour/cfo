package com.jagsits.financial.common;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class MapsTest implements WithAssertions {

    @Test
    void getRequiredReturnsPresentValueAndThrowsWhenMissing() {
        var map = Map.of("a", 1);
        assertThat(Maps.getRequired(map, "a")).isEqualTo(1);
        assertThatThrownBy(() -> Maps.getRequired(map, "b")).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void copyOfIsolatesPreservesOrderAndAllowsNullLookupsAndValues() {
        var empty = Maps.copyOf(new LinkedHashMap<String, Integer>());
        assertThat(empty).isEmpty();
        assertThat(empty.get(null)).isNull();
        assertThat(empty.containsKey(null)).isFalse();
        assertThatThrownBy(() -> empty.put("a", 1)).isInstanceOf(UnsupportedOperationException.class);

        var source = new LinkedHashMap<String, Integer>();
        source.put("second", 2);
        source.put("first", null);
        source.put("third", 3);
        var copy = Maps.copyOf(source);
        source.put("fourth", 4);

        assertThat(copy.keySet()).containsExactly("second", "first", "third");
        assertThat(copy.get("first")).isNull();
        assertThat(copy.containsKey("first")).isTrue();
        assertThat(copy.get(null)).isNull();
        assertThatThrownBy(() -> copy.put("x", 9)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void copyOfIdentityDistinguishesEqualInstancesByReferenceAndAllowsNullLookups() {
        var empty = Maps.copyOfIdentity(new IdentityHashMap<String, Integer>());
        assertThat(empty).isEmpty();
        assertThat(empty.get(null)).isNull();

        String k1 = new String("same");
        String k2 = new String("same");
        var source = new IdentityHashMap<String, Integer>();
        source.put(k1, 1);
        source.put(k2, 2);
        var copy = Maps.copyOfIdentity(source);
        source.clear();

        assertThat(copy.get(k1)).isEqualTo(1);
        assertThat(copy.get(k2)).isEqualTo(2);
        assertThat(copy.get(new String("same"))).isNull();
        assertThat(copy.get(null)).isNull();
        assertThatThrownBy(() -> copy.put(k1, 9)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void copyOfSortedPreservesComparatorWhenEmptyAndNonEmpty() {
        var emptyNatural = Maps.copyOfSorted(new TreeMap<String, Integer>());
        assertThat(emptyNatural).isEmpty();
        assertThat(emptyNatural.comparator()).isNull();

        Comparator<String> reverse = Comparator.reverseOrder();
        var emptyCustom = Maps.copyOfSorted(new TreeMap<String, Integer>(reverse));
        assertThat(emptyCustom).isEmpty();
        assertThat(emptyCustom.comparator()).isSameAs(reverse);

        var source = new TreeMap<String, Integer>(reverse);
        source.put("a", 1);
        source.put("c", 3);
        source.put("b", 2);
        var copy = Maps.copyOfSorted(source);
        source.put("d", 4);

        assertThat(copy.comparator()).isSameAs(reverse);
        assertThat(copy.keySet()).containsExactly("c", "b", "a");
        assertThatThrownBy(() -> copy.put("z", 9)).isInstanceOf(UnsupportedOperationException.class);
    }
}
