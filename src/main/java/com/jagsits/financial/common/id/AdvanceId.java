package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

/** An advance of a shareholder's debt, as a repayment names the one it's for. */
public final class AdvanceId extends StringId {

    private AdvanceId(String value) {
        super(value);
    }

    @JsonCreator
    public static AdvanceId of(String value) {
        return new AdvanceId(value);
    }
}
