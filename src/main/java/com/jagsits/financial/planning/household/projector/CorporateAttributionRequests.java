package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Single {@code *Requests} seam for building {@link CorporateAttributionRequest}s in the household projector. */
final class CorporateAttributionRequests {

    private CorporateAttributionRequests() {}

    static CorporateAttributionRequest of(
            Year year,
            List<CorporateAttributionRequest.Period> periods,
            CorporateAttributionRequest.@Nullable Transfer transfer,
            CorporateAttributionRequest.@Nullable Loan loan,
            List<CorporateAttributionRequest.Dividend> dividendsOnShares,
            Collection<CorporateAttributionRequest.Person> persons) {
        return CorporateAttributionRequest.builder()
                .year(year)
                .periods(periods)
                .transfer(transfer)
                .loan(loan)
                .interestReceived(Money.ZERO)
                .dividendsOnShares(dividendsOnShares)
                .persons(List.copyOf(persons))
                .build();
    }
}
