package com.jagsits.financial.common.specification.property;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Lists of an arbitrary's draws, their size any from the least to the most, each as likely. */
public final class ListArbitrary<T> implements Arbitrary<List<T>> {

    /** The most elements of a list given no size. */
    static final int DEFAULT_MOST = 32;

    private final Arbitrary<T> element;
    private final int least;
    private final int most;
    private final @Nullable Function<T, Object> uniqueBy;

    ListArbitrary(Arbitrary<T> element, int least, int most, @Nullable Function<T, Object> uniqueBy) {
        this.element = element;
        this.least = least;
        this.most = most;
        this.uniqueBy = uniqueBy;
    }

    public ListArbitrary<T> ofSize(int size) {
        return new ListArbitrary<>(element, size, size, uniqueBy);
    }

    public ListArbitrary<T> ofMinSize(int size) {
        return new ListArbitrary<>(element, size, Math.max(most, size), uniqueBy);
    }

    public ListArbitrary<T> ofMaxSize(int size) {
        return new ListArbitrary<>(element, Math.min(least, size), size, uniqueBy);
    }

    /** No two elements with the same {@code key}: one that repeats a key is drawn again. */
    public ListArbitrary<T> uniqueElements(Function<T, Object> key) {
        return new ListArbitrary<>(element, least, most, key);
    }

    @Override
    public List<T> draw(Source source) {
        int size = least + (int) source.next(most - least + 1L);
        var list = new ArrayList<T>(size);
        var keys = new HashSet<Object>();
        int misses = 0;
        while (list.size() < size) {
            T value = element.draw(source);
            if (uniqueBy != null && !keys.add(uniqueBy.apply(value))) {
                if (++misses == MISSES) {
                    throw new IllegalStateException("a list of unique elements refused " + MISSES + " draws");
                }
                continue;
            }
            list.add(value);
        }
        return list;
    }
}
