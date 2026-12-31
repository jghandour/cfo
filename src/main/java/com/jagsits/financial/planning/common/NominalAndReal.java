package com.jagsits.financial.planning.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Real: deflated to startDate dollars (nominal ÷ the year's inflation index). */
@Builder(toBuilder = true)
public record NominalAndReal<T>(T nominal, T real) {

    public NominalAndReal {
        requireNonNull(nominal);
        requireNonNull(real);
    }

    public static <T extends Deflatable<T>> NominalAndReal<T> of(T nominal, Factor inflationFactor) {
        return NominalAndReal.<T>builder()
                .nominal(nominal)
                .real(nominal.deflate(inflationFactor))
                .build();
    }

    public static <T extends Deflatable<T>> @Nullable NominalAndReal<T> ofNullable(
            @Nullable T nominal, Factor inflationFactor) {
        return nominal == null ? null : of(nominal, inflationFactor);
    }

    public static <K, V extends Deflatable<V>> Map<K, NominalAndReal<V>> each(Map<K, V> rows, Factor inflationFactor) {
        var pairs = new LinkedHashMap<K, NominalAndReal<V>>();
        rows.forEach((k, v) -> pairs.put(k, of(v, inflationFactor)));
        return pairs;
    }

    /** None when it's empty, so the response leaves it out. */
    public static <K> @Nullable NominalAndReal<Map<K, Money>> amounts(Map<K, Money> nominal, Factor inflationFactor) {
        if (nominal.isEmpty()) {
            return null;
        }
        return NominalAndReal.<Map<K, Money>>builder()
                .nominal(nominal)
                .real(Deflatable.deflateEach(nominal, inflationFactor))
                .build();
    }
}
