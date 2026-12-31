package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.common.NominalAndReal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

/**
 * Outcomes for tests of what reads them (a search), without projecting: their flows are package-private.
 */
public final class ProjectionOutcomes {

    private ProjectionOutcomes() {}

    /**
     * Paid everything over {@code years} from {@code start}, with no flows, leaving {@code toHeirs} (also the after-tax
     * estate and the net worth), the same in real dollars.
     */
    public static ProjectionOutcome funded(Year start, int years, Money toHeirs) {
        var end = NetWorth.of(toHeirs, Money.ZERO, Money.ZERO).toBuilder()
                .afterTaxEstate(toHeirs)
                .toHeirs(toHeirs)
                .build();
        return ProjectionOutcome.builder()
                .startYear(start)
                .lastYear(start.plusYears(years - 1))
                .unsettled(List.of())
                .end(NominalAndReal.<NetWorth>builder().nominal(end).real(end).build())
                .totals(NominalAndReal.<FlowAmounts>builder()
                        .nominal(FlowAmounts.NONE)
                        .real(FlowAmounts.NONE)
                        .build())
                .retired(LocalDate.of(start.getValue(), 1, 1))
                .daysToRetirement(0)
                .lowestReserve(Money.ZERO)
                .tables(TablesUsed.NONE)
                .build();
    }
}
