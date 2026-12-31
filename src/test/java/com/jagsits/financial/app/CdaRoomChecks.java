package com.jagsits.financial.app;

import org.assertj.core.api.WithAssertions;

/**
 * Every capital dividend the household's draws type against the CDA quoted as the corporation's year runs to its day
 * (CdaRoom) agrees with the account the year's return finds that day, but for a cause the plan names and runs again for
 * (DividendElections' agreement check): one of no named cause is a fault, warned of as CDA_QUOTE_DISAGREED.
 */
final class CdaRoomChecks implements WithAssertions {

    void theQuotedRoomAgreesWithTheReturn(PlanCase plan) {
        assertThat(plan.projection().warnings())
                .as("%s: a capital dividend typed against a CDA the return doesn't find", plan)
                .noneMatch(w -> w.nominal().code().equals("CDA_QUOTE_DISAGREED"));
    }
}
