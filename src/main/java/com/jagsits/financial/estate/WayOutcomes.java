package com.jagsits.financial.estate;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.util.List;

/**
 * What the pipeline and the line 100 searches ask of their run (DefaultSharesAtDeathCalculator.Run): a way's outcome
 * of a deceased's holdings, and the noise the request's final returns add to a search's measure.
 */
interface WayOutcomes {

    /** {@code way}'s outcome of {@code person}'s holdings {@code held}, its final return filed. */
    SharesAtDeath.Outcome outcome(
            Way way, PersonId person, List<Held> held, Province province, PersonalTaxResponse withoutShares);

    /**
     * Same as {@link #outcome} for a search trial whose final return is never reported (omitting marginal rates while
     * choosing).
     */
    default SharesAtDeath.Outcome trialOutcome(
            Way way, PersonId person, List<Held> held, Province province, PersonalTaxResponse withoutShares) {
        return outcome(way, person, held, province, withoutShares);
    }

    /** The noise the request's final returns add to a search's measure. */
    WorkingMoney filingNoise();

    /** Base return rounding noise for {@code person}'s final return and their estate's T3 in {@code province}. */
    WorkingMoney baseReturnNoise(PersonId person, Province province);
}
