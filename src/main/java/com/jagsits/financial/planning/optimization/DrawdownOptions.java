package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates.FillTarget;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** How the plan draws down: its split, order, strategy, CPP sharing, income targets and RRSP deduction floors. */
final class DrawdownOptions {

    private DrawdownOptions() {}

    /** The strategies' presets are the plan as sent, with its sources as it gave them, not as normalizing fills them. */
    static List<Offer> offers(
            ProjectionRequest sent,
            Variant base,
            PlanCalendar calendar,
            StrategyPlanner strategies,
            PersonalTaxCalculator personalTax) {
        var plan = calendar.normalized();
        var offers = new ArrayList<Offer>();
        DrawdownSplit.open(plan).ifPresent(offers::add);
        SourceOrder.open(plan).ifPresent(offers::add);
        StrategyChoice.open(
                        Arrays.stream(Strategy.values())
                                .map(s -> strategies.preset(sent, s))
                                .toList(),
                        sent.getDrawdown())
                .ifPresent(offers::add);
        boolean couple = plan.getTaxpayers().stream()
                .anyMatch(t -> calendar.events().findPartner(t.getId()).isPresent());
        if (couple && plan.getTaxpayers().stream().anyMatch(t -> t.findCpp().isPresent())) {
            offers.add(CppSharing.open(plan));
        }
        for (var target : plan.getDrawdown().getIncomeTargets()) {
            // A target for each person takes the first's.
            var fillTo = fillTo(
                    personalTax,
                    Optional.ofNullable(target.getPersonId())
                            .flatMap(plan::findTaxpayer)
                            .orElse(plan.getTaxpayers().getFirst()),
                    base.startYear());
            IncomeFloor.open(target, fillTo).ifPresent(offers::add);
            IncomeCeiling.open(target, fillTo).ifPresent(offers::add);
        }
        for (var taxpayer : plan.getTaxpayers()) {
            // Their RRSPs, or a spouse's they may contribute to.
            var partner = calendar.events().findPartner(taxpayer.getId());
            if (plan.getAccounts().stream()
                    .anyMatch(a -> a.becomesRrif()
                            && a.findOwnerId()
                                    .filter(o -> o.equals(taxpayer.getId())
                                            || partner.filter(o::equals).isPresent())
                                    .isPresent())) {
                RrspDeductionFloor.open(plan, taxpayer.getId(), fillTo(personalTax, taxpayer, base.startYear()))
                        .ifPresent(offers::add);
            }
        }
        return offers;
    }

    /**
     * The incomes worth trying as a floor or a ceiling on a person's taxable income: their band tops and OAS recovery
     * threshold in the plan's first year (startDate dollars, as a floor is), at their age then.
     */
    private static List<Money> fillTo(PersonalTaxCalculator personalTax, Taxpayer person, Year year) {
        return personalTax
                .marginalRates(year, person.provinceIn(year), Years.between(Year.from(person.getBirthDate()), year))
                .getFillTargets()
                .stream()
                .map(FillTarget::income)
                .toList();
    }
}
