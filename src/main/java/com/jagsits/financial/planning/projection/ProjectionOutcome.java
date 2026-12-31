package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.planning.common.NominalAndReal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a search compares candidate plans by, the same figures a projection's response reports.
 *
 * @param startYear                   the first year projected, partial when the plan starts after January 1
 * @param firstCorporateShortfallYear the first year a corporation couldn't pay what it owes from its cash and
 *                                    investments (its shortfall); empty if never
 * @param unsettled                   the years a solver stopped short: the books approximate, or a target missed
 *     (Solver)
 * @param retired                     when the last taxpayer retires (the household fully retired), the start if before
 * @param lowestReserve               the least, in real dollars, the household's accounts it can draw without tax
 *     (cash, TFSAs, non-registered: not taxed on withdrawal) held at a year end
 */
@Builder(toBuilder = true)
public record ProjectionOutcome(
        Year startYear,
        Year lastYear,
        @Nullable Year firstShortfallYear,
        @Nullable Year firstCorporateShortfallYear,
        List<Warning> unsettled,
        NominalAndReal<NetWorth> end,
        NominalAndReal<FlowAmounts> totals,
        LocalDate retired,
        long daysToRetirement,
        @Planner @JsonIgnore Money lowestReserve,
        @JsonIgnore TablesUsed tables) {

    public ProjectionOutcome {
        requireNonNull(startYear);
        requireNonNull(lastYear);
        unsettled = List.copyOf(unsettled);
        requireNonNull(end);
        requireNonNull(totals);
        requireNonNull(retired);
        requireNonNull(lowestReserve);
        requireNonNull(tables);
    }

    public Optional<Year> findFirstShortfallYear() {
        return Optional.ofNullable(firstShortfallYear);
    }

    /**
     * Earliest year the household or a corporation ran short, or a solver left the books approximate; empty when
     * funded and settled (a fill or pension split short of its target leaves every amount as booked).
     */
    public Optional<Year> findFirstFailureYear() {
        Year first = earlier(firstShortfallYear, firstCorporateShortfallYear);
        for (var warning : unsettled) {
            if (Solver.leavesBooksApproximate(warning)) {
                first = earlier(first, requireNonNullElse(warning.year(), startYear));
            }
        }
        return Optional.ofNullable(first);
    }

    private static @Nullable Year earlier(@Nullable Year a, @Nullable Year b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isBefore(b) ? a : b;
    }
}
