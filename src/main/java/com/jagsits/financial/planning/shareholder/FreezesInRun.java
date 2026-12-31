package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;

/**
 * One run's freezes ({@link Freezes#of}), each year's worked out once from the run so far as the year starts: the
 * corporate attribution rule's terms and TOSI's holdings read the same.
 */
@RequiredArgsConstructor
public final class FreezesInRun {

    private final CorporateTaxCalculator corporateTax;
    private final List<Corporation> corporations;
    private final Set<PersonId> taxpayers;
    private final LifeEvents events;
    private final Market market;
    private final LawChanges lawChanges;
    private final Shareholders shareholders;
    private final Map<Year, Freezes.Result> freezesCache = new HashMap<>();
    /** Each freeze's parts as it took effect: its wind-up is the run's year end before it, which later years keep. */
    private final Map<CorporationId, Freezes.Valued> valued = new HashMap<>();

    Freezes.Result in(Year year, CorporateAttributions.SoFar run) {
        return freezesCache.computeIfAbsent(
                year,
                _ -> Freezes.of(
                        Freezes.Inputs.builder()
                                .corporateTax(corporateTax)
                                .corporations(corporations)
                                .taxpayers(taxpayers)
                                .lastYear(year)
                                .years(run.corporations())
                                .paidIn(run.paidByCorporations())
                                .events(events)
                                .market(market)
                                .lawChanges(lawChanges)
                                .windUpLosses(run.windUpLosses())
                                .shareholders(shareholders)
                                .redemptions(run.freezeRedemptions())
                                .build(),
                        valued));
    }
}
