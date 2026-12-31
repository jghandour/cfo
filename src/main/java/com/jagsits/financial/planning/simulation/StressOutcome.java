package com.jagsits.financial.planning.simulation;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.planning.common.NominalAndReal;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * @param firstShortfallYear          the first year the household or a corporation ran short, or a solver left the
 *                                    books approximate; none if funded and settled
 * @param firstHouseholdShortfallYear the first year the household ran short; none if never
 * @param firstCorporateShortfallYear the first year a corporation ran short; none if never
 * @param unsettled                   the years a solver stopped short: the books approximate, or a target missed
 * @param lastYear                    the final year of the projection
 * @param lowestReserve               the least, in real dollars, the household's liquid accounts held at a year end
 */
@Builder(toBuilder = true)
record StressOutcome(
        @Nullable Year firstShortfallYear,
        @Nullable Year firstHouseholdShortfallYear,
        @Nullable Year firstCorporateShortfallYear,
        List<Warning> unsettled,
        Year lastYear,
        boolean funded,
        @Planner Money lowestReserve,
        NominalAndReal<Amounts> amounts) {

    StressOutcome {
        unsettled = List.copyOf(unsettled);
        requireNonNull(lastYear);
        requireNonNull(lowestReserve);
        requireNonNull(amounts);
    }

    /**
     * @param toHeirs       the end of the plan's: the Overview's highlight
     * @param toHeirsChange against the plan's (none for the plan itself)
     */
    @Builder(toBuilder = true)
    record Amounts(
            @Planner Money shortfall,
            @Planner Money toHeirs,
            @Planner Money toHeirsChange) {

        public Amounts {
            requireNonNull(shortfall);
            requireNonNull(toHeirs);
            requireNonNull(toHeirsChange);
        }
    }
}
