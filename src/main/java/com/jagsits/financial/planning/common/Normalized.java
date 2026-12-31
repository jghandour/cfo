package com.jagsits.financial.planning.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Warning;
import java.util.List;
import lombok.Builder;

@Builder(toBuilder = true)
public record Normalized<T>(T value, List<Warning> added) {

    public Normalized {
        requireNonNull(value);
        added = List.copyOf(added);
    }

    public static <T> Normalized<T> of(T value) {
        return Normalized.<T>builder().value(value).added(List.of()).build();
    }
}
