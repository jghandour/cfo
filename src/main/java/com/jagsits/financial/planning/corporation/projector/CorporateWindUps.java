package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.WindUpYear;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What the plan's closing corporations' wind-ups take as facts.
 *
 * @param policies each one's life insurance policies on its closing day
 * @param freezes  each one's estate freeze in effect on its closing day; none: none is
 */
@Builder(toBuilder = true)
public record CorporateWindUps(
        Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policies,
        Map<CorporationId, ClosingFreezeClasses> freezes) {

    public CorporateWindUps {
        policies = unmodifiableMap(new LinkedHashMap<>(policies));
        freezes = unmodifiableMap(new LinkedHashMap<>(freezes));
    }
}
