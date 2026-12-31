package com.jagsits.financial.planning.projection;

import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.util.ArrayList;
import java.util.List;

final class PlanFlows {

    private final List<HouseholdFlow.Scheduled> household = new ArrayList<>();
    private final List<CorporateFlow.Scheduled> corporate = new ArrayList<>();

    void add(HouseholdFlow.Scheduled flow) {
        household.add(flow);
    }

    void add(CorporateFlow.Scheduled flow) {
        corporate.add(flow);
    }

    int householdSize() {
        return household.size();
    }

    List<HouseholdFlow.Scheduled> household() {
        return List.copyOf(household);
    }

    List<CorporateFlow.Scheduled> corporate() {
        return List.copyOf(corporate);
    }
}
