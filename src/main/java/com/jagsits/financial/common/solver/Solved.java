package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import lombok.Builder;

@Builder(toBuilder = true)
public record Solved<T>(T value, Convergence convergence) {

    public Solved {
        requireNonNull(value);
        requireNonNull(convergence);
    }

    public static <T> Solved<T> of(T value, Convergence convergence) {
        return Solved.<T>builder().value(value).convergence(convergence).build();
    }
}
