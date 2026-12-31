package com.jagsits.financial.planning.corporation.projector;

import java.util.List;

public interface CorporateProjector {
    /**
     * Each year of the plan with the {@code flows} it schedules. A corporation the policies give no funding rule funds a
     * payment its cash-flow account can't from its other cash accounts as listed, then its investments by value. Tax
     * is worked out under the plan's law changes (a stress case's). {@code caches}: the corporate tax calculator's and
     * its rules' answers, kept by the caller ({@link #caches}).
     */
    CorporateSimulation project(
            CorporatePlan plan,
            CorporatePolicies policies,
            CorporateWindUps windUps,
            CorporateRound round,
            List<CorporateFlow.Scheduled> flows,
            CorporateCaches caches);

    /** For flows decided as the years go (corporate funding of the household). */
    CorporateSimulation start(
            CorporatePlan plan,
            CorporatePolicies policies,
            CorporateWindUps windUps,
            CorporateRound round,
            CorporateCaches caches);

    /** The corporate tax calculator's and its rules' answers, kept through one projection. */
    CorporateCaches caches();
}
