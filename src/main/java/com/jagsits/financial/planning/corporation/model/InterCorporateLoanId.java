package com.jagsits.financial.planning.corporation.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.jagsits.financial.common.id.StringId;

public final class InterCorporateLoanId extends StringId {

    private InterCorporateLoanId(String value) {
        super(value);
    }

    @JsonCreator
    public static InterCorporateLoanId of(String value) {
        return new InterCorporateLoanId(value);
    }
}
