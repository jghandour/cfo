package com.jagsits.financial.common;

import java.util.Collection;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.ToString;

/**
 * A request every election of which is given: a pure calculator takes only this, so it can't be handed one with an
 * election left to choose. Made only once every election is checked given (by validation, or by the {@link
 * OptimizingCalculator} after choosing).
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
public final class Elected<Q> {

    private final Q request;

    /**
     * The request, once every election is given.
     *
     * @throws IllegalArgumentException naming the elections the request leaves out
     */
    public static <Q> Elected<Q> of(Q request, Collection<? extends Election<Q>> elections) {
        var missing = elections.stream()
                .filter(e -> !e.given(request))
                .map(Election::formLine)
                .collect(Collectors.joining(", "));
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Elections not given: " + missing);
        }
        return new Elected<>(request);
    }

    public Q request() {
        return request;
    }
}
