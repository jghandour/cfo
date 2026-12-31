package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class SearchId extends StringId {

    private SearchId(String value) {
        super(value);
    }

    @JsonCreator
    public static SearchId of(String value) {
        return new SearchId(value);
    }
}
