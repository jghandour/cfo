package com.jagsits.financial.planning.common;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Amounts added up by key in place, for books that add a flow at a time. Read as a map that doesn't change, and their
 * total, each made once until the next add.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Totals<K> {

    private final UnaryOperator<Map<K, Money>> copier;

    private @Nullable Map<K, Money> amounts;
    private @Nullable Money total;
    private @Nullable Map<K, Money> read;

    public static <K> Totals<K> byKey() {
        return new Totals<>(amounts -> amounts.isEmpty() ? new HashMap<>() : new HashMap<>(amounts));
    }

    public static <K> Totals<K> inOrder() {
        return new Totals<>(amounts -> amounts.isEmpty() ? new LinkedHashMap<>() : new LinkedHashMap<>(amounts));
    }

    public static <K extends Enum<K>> Totals<K> byEnum(Class<K> type) {
        return new Totals<>(amounts -> {
            if (amounts instanceof EnumMap<K, Money> existing) {
                return new EnumMap<>(existing);
            }
            var copy = new EnumMap<K, Money>(type);
            if (!amounts.isEmpty()) {
                copy.putAll(amounts);
            }
            return copy;
        });
    }

    public Totals<K> copy() {
        var copy = new Totals<>(copier);
        if (amounts == null || amounts.isEmpty()) {
            return copy;
        }
        copy.amounts = copier.apply(amounts);
        copy.total = total;
        copy.read = read;
        return copy;
    }

    /** Adds each of the other's amounts, in its order. */
    public void addAll(Totals<K> other) {
        var otherAmounts = other.amounts;
        if (otherAmounts == null || otherAmounts.isEmpty()) {
            return;
        }
        if (amounts == null) {
            amounts = copier.apply(otherAmounts);
            total = other.total;
            read = other.read;
            return;
        }
        for (var entry : otherAmounts.entrySet()) {
            amounts.merge(entry.getKey(), entry.getValue(), Money::plus);
        }
        total = null;
        read = null;
    }

    public void add(K key, Money amount) {
        if (amounts == null) {
            amounts = copier.apply(Map.of());
        }
        amounts.merge(key, amount, Money::plus);
        total = null;
        read = null;
    }

    public Money get(K key) {
        return amounts == null ? Money.ZERO : amounts.getOrDefault(key, Money.ZERO);
    }

    public Money total() {
        var total = this.total;
        if (total == null) {
            total = amounts == null || amounts.isEmpty() ? Money.ZERO : Money.sum(amounts.values());
            this.total = total;
        }
        return total;
    }

    public Map<K, Money> asMap() {
        var read = this.read;
        if (read == null) {
            read = amounts == null || amounts.isEmpty() ? Map.of() : unmodifiableMap(copier.apply(amounts));
            this.read = read;
        }
        return read;
    }
}
