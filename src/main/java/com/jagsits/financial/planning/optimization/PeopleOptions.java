package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.PensionRules;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The decisions of each person: when they retire and start CPP and OAS. */
final class PeopleOptions {

    private PeopleOptions() {}

    static List<Offer> offers(
            Variant base, PlanCalendar calendar, Function<Variant, PlanCalendar> calendars, PensionRules pensionRules) {
        var offers = new ArrayList<Offer>();
        for (var taxpayer : calendar.normalized().getTaxpayers()) {
            RetirementDate.open(taxpayer, calendar).ifPresent(offers::add);
            if (taxpayer.findCpp().isPresent()) {
                CppStartAge.open(taxpayer.getId(), base, calendars, pensionRules)
                        .ifPresent(offers::add);
            }
            if (taxpayer.findOas().isPresent()) {
                OasStartAge.open(taxpayer.getId(), base, calendars, pensionRules)
                        .ifPresent(offers::add);
            }
        }
        return offers;
    }
}
