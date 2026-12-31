package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.household.projector.PersonRoom;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The plan's flows summed over its run.
 *
 * @param real the same in startDate dollars (each year's amount deflated, then summed)
 */
@With
@Builder(toBuilder = true)
public record PlanTotals(
        @Nullable Year firstShortfallYear,
        @Planner @Nullable NominalAndReal<Map<AccountId, Money>> closingBalances,
        Map<PersonId, NominalAndReal<PersonRoom>> closingContributionRoom,
        FlowAmounts nominal,
        FlowAmounts real,
        @Nullable Map<PersonId, NominalAndReal<DependantTotals>> dependants,
        @Nullable Map<CorporationId, NominalAndReal<CorporateTotals>> corporations) {

    public PlanTotals {
        closingContributionRoom = unmodifiableMap(new LinkedHashMap<>(closingContributionRoom));
        dependants = dependants == null ? null : unmodifiableMap(new LinkedHashMap<>(dependants));
        corporations = corporations == null ? null : unmodifiableMap(new LinkedHashMap<>(corporations));
        requireNonNull(nominal);
        requireNonNull(real);
    }
}
