package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class TransferId extends StringId implements BudgetItemId {

    private TransferId(String value) {
        super(value);
    }

    @JsonCreator
    public static TransferId of(String value) {
        return new TransferId(value);
    }
}
