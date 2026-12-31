package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * What a round of the projection's runs gives its corporations' run, as the rounds before left it.
 *
 * @param elections     how class dividends out of their pools are paid
 * @param payrolls      each year's corporations' payroll of the salaries they pay, which each completes with how it
 *     remits and its payroll tax
 * @param yearEndValues what they're worth at each year's end the run closes, for the next year's association by value
 *     (Associations.valuedBy)
 * @param trustPayouts  what the plan's trusts pay its corporations of the dividends they receive, as their T3s decide
 *     them (NONE where no trust names a corporation)
 */
@Builder(toBuilder = true)
public record CorporateRound(
        TradeRecord trades,
        LastRunPools elections,
        @ByCalendarYear("a payroll's year") Map<Year, Map<CorporationId, PayrollRequest>> payrolls,
        YearEndValues yearEndValues,
        TrustPayoutsToCorporations trustPayouts) {

    public CorporateRound {
        requireNonNull(trades);
        requireNonNull(elections);
        payrolls = unmodifiableMap(new LinkedHashMap<>(payrolls));
        requireNonNull(yearEndValues);
        requireNonNull(trustPayouts);
    }
}
