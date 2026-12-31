package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.util.ArrayList;
import java.util.List;

/** Each income's amount, end and salary target. */
final class IncomeOptions {

    private IncomeOptions() {}

    /** A salary target's own is the amount as sent: normalizing adds a growth to a fixed one. */
    static List<Offer> offers(ProjectionRequest sent, PlanCalendar calendar) {
        var plan = calendar.normalized();
        var offers = new ArrayList<Offer>();
        for (var income : plan.getIncomes()) {
            IncomeAmount.open(income, plan).ifPresent(offers::add);
            IncomeEnd.open(income, plan, calendar).ifPresent(offers::add);
            sent.getIncomes().stream()
                    .filter(i -> i.getId().equals(income.getId()))
                    .forEach(i -> SalaryTargetChoice.open(i).ifPresent(offers::add));
        }
        return offers;
    }
}
