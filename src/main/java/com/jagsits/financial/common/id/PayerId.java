package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

/** Who paid a slip: a plan's corporation or account, or any name the caller gives one. */
public final class PayerId extends StringId {

    private PayerId(String value) {
        super(value);
    }

    @JsonCreator
    public static PayerId of(String value) {
        return new PayerId(value);
    }
}
