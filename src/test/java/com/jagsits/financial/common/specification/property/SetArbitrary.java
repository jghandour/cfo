package com.jagsits.financial.common.specification.property;

import java.util.LinkedHashSet;
import java.util.Set;

/** Sets of an arbitrary's draws, their size any from the least to the most, each as likely. */
public final class SetArbitrary<T> implements Arbitrary<Set<T>> {

    private final ListArbitrary<T> distinct;

    SetArbitrary(ListArbitrary<T> distinct) {
        this.distinct = distinct;
    }

    public SetArbitrary<T> ofMinSize(int size) {
        return new SetArbitrary<>(distinct.ofMinSize(size));
    }

    public SetArbitrary<T> ofMaxSize(int size) {
        return new SetArbitrary<>(distinct.ofMaxSize(size));
    }

    @Override
    public Set<T> draw(Source source) {
        return new LinkedHashSet<>(distinct.draw(source));
    }
}
