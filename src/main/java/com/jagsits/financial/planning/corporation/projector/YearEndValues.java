package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.planning.corporation.model.Associations;
import java.util.List;

/**
 * What the corporations are worth at a year's end the run has closed, for the next year's association by value (s.
 * 256(1.2)(c), (d), s. 186(4)(b): Associations.valuedBy).
 */
@FunctionalInterface
public interface YearEndValues {

    /**
     * The associated corporations' worth at the year's end.
     *
     * @param filed        the run's years so far, the last the one closed
     * @param windUpLosses the run's, which a wind-up's own loss carries back to (ShareValues)
     */
    Associations.Worth of(List<CorporationsYear> filed, WindUpLosses windUpLosses);
}
