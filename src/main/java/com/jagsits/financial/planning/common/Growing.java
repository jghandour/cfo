package com.jagsits.financial.planning.common;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Optional;

public interface Growing {

    Optional<Growth> findGrowth();

    @JsonIgnore
    default Growth getGrowth() {
        return findGrowth().orElseThrow(() -> new IllegalStateException(this + " isn't normalized"));
    }
}
