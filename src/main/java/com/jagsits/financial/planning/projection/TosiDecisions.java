package com.jagsits.financial.planning.projection;

import java.time.Year;

/**
 * Decides each year's TOSI where the run gives the facts. Public as {@link FreezeTerms}' answer, which a proxy of the bean (the counts' test) must reach.
 */
@FunctionalInterface
public interface TosiDecisions {
    /** Decides the year's TOSI where the run gives the facts (a frozen corporation's holdings and values). */
    void decide(Year year, RunSoFar soFar);
}
