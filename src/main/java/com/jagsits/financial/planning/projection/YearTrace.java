package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * The flows a year applied, in the order they were booked, nominal only: the household's (the plan's and the engine's
 * own) and each corporation's (its last settlement round's); and each employee's T4 from each employer.
 *
 * @param paidBeforeStart the start year's payments before the projection's start, booked to its return alone (no money
 *     moving in the plan): with the household's Income flows, what the year's T4s and T5s report; a plan corporation's
 *     dividends among them are also in its own flows, booked to its return alone
 */
@Builder(toBuilder = true)
record YearTrace(
        List<HouseholdFlow> household,
        List<HouseholdFlow.Income> paidBeforeStart,
        Map<CorporationId, List<CorporateFlow>> corporations,
        List<IncomeProjector.EmployeeT4> t4Slips) {
    YearTrace {
        household = List.copyOf(household);
        paidBeforeStart = List.copyOf(paidBeforeStart);
        t4Slips = List.copyOf(t4Slips);
        // In the plan's order: Map.copyOf's order changes from run to run.
        corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
    }
}
