package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.investment.LossHarvesting;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * The plan's choices for its corporations' runs.
 *
 * @param funding       how each funds a payment its cash-flow account can't (the plan's funding rule for it); one
 *     without: its other cash accounts as listed, then its investments by value (CorporateFundingOrder)
 * @param dividendPools the class dividends its pools pay in the funding order
 */
@Builder(toBuilder = true)
public record CorporatePolicies(
        Map<CorporationId, FundingPolicy> funding, FundingDividendPools dividendPools, LossHarvesting lossHarvesting) {

    public CorporatePolicies {
        funding = unmodifiableMap(new LinkedHashMap<>(funding));
        requireNonNull(dividendPools);
        requireNonNull(lossHarvesting);
    }
}
