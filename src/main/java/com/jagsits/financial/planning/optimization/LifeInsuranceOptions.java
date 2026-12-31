package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import java.util.ArrayList;
import java.util.List;

/** Whether each policy is held, who owns it and its amount. */
final class LifeInsuranceOptions {

    private LifeInsuranceOptions() {}

    static List<Offer> offers(PlanCalendar calendar) {
        var plan = calendar.normalized();
        var offers = new ArrayList<Offer>();
        plan.getLifeInsurance().stream().map(LifeInsurance::open).forEach(offers::add);
        plan.getLifeInsurance().forEach(policy -> PolicyOwner.open(policy, plan).ifPresent(offers::add));
        plan.getLifeInsurance().forEach(policy -> PolicyAmount.open(policy).ifPresent(offers::add));
        return offers;
    }
}
