package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.FundingSource;
import java.time.LocalDate;

/**
 * Shortfall funding and fills take from either the same way; a corporation's withdrawal for a short payment goes to its
 * recipients, levelled.
 */
interface HouseholdSource extends FundingSource {

    /**
     * Whether a fill may take from it for the person on the day (a corporation only pays them free of TOSI).
     */
    boolean canFill(PersonId personId, LocalDate date);

    /** Tops the person up by this; what the fill's account receives (a corporation's other holders paid their part). */
    Money fill(PersonId personId, Money gross, LocalDate date);

    default Money fillMaximum(PersonId personId, Money most, LocalDate date) {
        return most;
    }

    default Money topUpRoom(PersonId personId, int run, Money most, LocalDate date) {
        return most;
    }
}
