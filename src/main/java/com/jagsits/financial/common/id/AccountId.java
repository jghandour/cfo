package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Optional;
import java.util.Set;

public final class AccountId extends StringId implements FundingSourceId {

    private AccountId(String value) {
        super(value);
    }

    @JsonCreator
    public static AccountId of(String value) {
        return new AccountId(value);
    }

    @Override
    public Optional<AccountId> findAccount() {
        return Optional.of(this);
    }

    /** `base`, or `base-2`, `base-3`, ... when it's taken: an id for an account normalization adds. */
    public static AccountId unused(String base, Set<AccountId> taken) {
        var id = of(base);
        for (int n = 2; taken.contains(id); n++) {
            id = of(base + "-" + n);
        }
        return id;
    }
}
