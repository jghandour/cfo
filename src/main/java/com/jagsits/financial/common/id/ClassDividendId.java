package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class ClassDividendId extends StringId {

    private ClassDividendId(String value) {
        super(value);
    }

    @JsonCreator
    public static ClassDividendId of(String value) {
        return new ClassDividendId(value);
    }
}
