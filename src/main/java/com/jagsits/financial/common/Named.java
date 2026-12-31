package com.jagsits.financial.common;

import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.id.StringId;
import org.jspecify.annotations.Nullable;

public interface Named<I extends StringId> extends Identifiable<I> {

    @Nullable
    String getName();

    default String displayName() {
        return requireNonNullElse(getName(), getId().value());
    }
}
