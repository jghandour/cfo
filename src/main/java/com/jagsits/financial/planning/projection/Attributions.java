package com.jagsits.financial.planning.projection;

import com.jagsits.financial.planning.household.projector.AccountPlan;
import java.time.Year;
import java.util.List;

/**
 * The corporations' income attributed to the household in a year, from the run so far. Public as {@link FreezeTerms}' answer, which a proxy of the bean (the counts' test) must reach.
 */
@FunctionalInterface
public interface Attributions {
    List<AccountPlan.CorporateAttribution> in(Year year, RunSoFar soFar);
}
