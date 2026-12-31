package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.Map;

/**
 * corporationId → personId → the most the household's dividends from it pay them in the year, as it starts (a classic freeze's preferred dividend entitlement). Public as {@link FreezeTerms}' answer, which a proxy of the bean (the counts' test) must reach.
 */
public interface DividendLimits {
    Map<CorporationId, Map<PersonId, Money>> in(Year year, RunSoFar soFar);
}
