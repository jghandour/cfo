package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

/**
 * The filed years a wind-up's net capital losses can carry back to (s. 111(1)(b)), and the years past the plan's end
 * run to a wind-up day so a loss can carry back to them too. The years run keep their returns.
 */
public interface WindUpLosses {

    /**
     * Up to three filed years before {@code windUpYear} as they stood at the close of {@code windUpYear - 1}, latest
     * first, for a wind-up's {@link CorporateTaxRequest#getPrecedingYears()}.
     */
    List<CorporateTaxRequest> precedingYears(Year windUpYear);

    /**
     * Past the plan's end, the corporations' years run on to the day the estate winds them up, with no household (the
     * estate holds the shares; nothing paid to the family): each full year, then the wind-up's year to the day before
     * it, its taxation year ending on it. None where it's the January 1 after the run. Filed as the plan's are, so a
     * wind-up's loss carries back to them; the plan's own years stay as run.
     * {@code flows}: what they're paid meanwhile (a claim the insurer pays past the plan's end).
     */
    List<CorporationsYear> runTo(LocalDate windUpDay, List<CorporateFlow.Scheduled> flows);
}
