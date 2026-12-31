package com.jagsits.financial.common.reference;

import static java.util.Objects.requireNonNull;

import lombok.Builder;

@Builder(toBuilder = true)
public record Undated<T extends ReferenceFile>(T file, TablesUsed used) {

    public Undated {
        requireNonNull(file);
        requireNonNull(used);
    }
}
