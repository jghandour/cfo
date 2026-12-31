package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.shareholder.CorporateAttributions;
import java.time.Year;
import java.util.Map;
import java.util.function.Function;

/**
 * The run as it stands while it goes, for what reads it as each year starts (a freeze's TOSI, attributions and dividend
 * limits) or ends (the corporations' year-end values): each read is of the run at that moment.
 */
interface RunSoFar {

    /** The household's years run so far and the corporations' as they stand; read once the household's run started. */
    PlanRun run();

    /**
     * Year → person → corporation → what the corporations paid the household: none before the household's run starts
     * (the corporations run apart from it, or start ahead of it).
     */
    Function<Year, Map<PersonId, Map<CorporationId, Money>>> paidByCorporations();

    /** The run so far as the freeze rules read it: its corporations, what they paid, their wind-ups' losses. */
    CorporateAttributions.SoFar attributions();
}
