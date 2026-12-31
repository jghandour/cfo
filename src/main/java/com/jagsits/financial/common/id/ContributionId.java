package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

/** A contribution of property to a trust, among the trust's. */
public final class ContributionId extends StringId {

    private ContributionId(String value) {
        super(value);
    }

    @JsonCreator
    public static ContributionId of(String value) {
        return new ContributionId(value);
    }
}
