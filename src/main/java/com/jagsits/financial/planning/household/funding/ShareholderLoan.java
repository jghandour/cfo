package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import lombok.Builder;

/**
 * Repaid tax-free at the shareholder's death and, when the funding order draws it (an ON_DEMAND loan it names), when a
 * payment runs short; up to what it owed at the start of the year (its yearly balance comes from
 * {@link CorporateFunding}).
 */
@Builder(toBuilder = true)
public record ShareholderLoan(
        CorporationId corporationId, AccountId loanAccountId, PersonId shareholderId, boolean drawn) {

    public ShareholderLoan {
        requireNonNull(corporationId);
        requireNonNull(loanAccountId);
        requireNonNull(shareholderId);
    }
}
