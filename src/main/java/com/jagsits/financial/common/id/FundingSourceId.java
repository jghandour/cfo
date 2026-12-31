package com.jagsits.financial.common.id;

import java.util.Optional;

public sealed interface FundingSourceId extends Id permits AccountId, CorporationId, DividendRun, DebtId {

    default Optional<AccountId> findAccount() {
        return Optional.empty();
    }

    default Optional<CorporationId> findCorporation() {
        return Optional.empty();
    }

    default Optional<DebtId> findDebt() {
        return Optional.empty();
    }
}
