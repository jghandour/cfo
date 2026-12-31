package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class ExpenseId extends StringId implements BudgetItemId {

    private ExpenseId(String value) {
        super(value);
    }

    @JsonCreator
    public static ExpenseId of(String value) {
        return new ExpenseId(value);
    }
}
