package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Optional;

public final class DebtId extends StringId implements FundingSourceId {

    private DebtId(String value) {
        super(value);
    }

    @JsonCreator
    public static DebtId of(String value) {
        return new DebtId(value);
    }

    @Override
    public Optional<DebtId> findDebt() {
        return Optional.of(this);
    }
}
