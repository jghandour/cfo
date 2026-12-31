package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.person.Timeline;
import java.nio.file.Path;
import java.time.Year;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/**
 * A person's U.S. social security benefits and their s. 110(1)(h) fact reach the personal tax calculator's request as
 * its two fields, the benefits off the request's pension income (pensionPlanIncome) so line 11500 holds them once: Alex
 * with $20,000 of them since before 1996 deducts $3,000 (15%) and $7,000 (35%), $10,000 on line 25600, as the household's
 * own tax gives it.
 */
class UsSocialSecurityRequestsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final Year FIRST = Year.of(2026);

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PersonalTaxEngine taxEngine = PlanningTestUtils.personalTaxEngine();
    private final PersonalTaxCalculator personalTaxCalculator = PlanningTestUtils.personalTaxCalculator();
    private final PersonalTaxRules taxRules = PlanningTestUtils.personalTaxRules();

    @Test
    void theBenefitsAndTheFactReachTheRequest() {
        var json = Json.mapper();
        var tree = (ObjectNode)
                json.readTree(Path.of("src/test/resources/scenarios/projections/household/couple-survivor/request.json")
                        .toFile());
        ((ObjectNode) tree.withArray("people").get(0)).put("usSocialSecurityBenefitsSinceBefore1996", true);
        var calendar = engine.calendar(json.treeToValue(tree, ProjectionRequest.class));
        var tax = householdTax(calendar);
        Money benefits = Money.of(20_000);
        var income = Map.of(
                ALEX,
                ReturnAmounts.NONE.toBuilder()
                        .lines(T1Income.builder().pensionIncome(benefits).build())
                        .usSocialSecurityBenefits(benefits)
                        .build());

        var request = tax.request(FIRST, income, Map.of(), Map.of());
        var alex = request.getPeople().stream()
                .filter(p -> p.getId().equals(ALEX))
                .findFirst()
                .orElseThrow();

        assertThat(alex.getUsSocialSecurityBenefits()).isEqualTo(benefits);
        assertThat(alex.isUsSocialSecurityBenefitsSinceBefore1996()).isTrue();
        assertThat(alex.getPensionPlanIncome()).isEqualTo(Money.ZERO);
        var own = tax.of(FIRST, income).get(ALEX);
        var calculated =
                personalTaxCalculator.calculate(request).people().get(ALEX).tax();
        assertThat(own.additionalDeductions()).isEqualTo(Money.of(10_000));
        assertThat(own.usSocialSecurityDeduction()).isEqualTo(Money.of(7_000));
        assertThat(calculated.additionalDeductions()).isEqualTo(own.additionalDeductions());
        assertThat(calculated.taxableIncome()).isEqualTo(own.taxableIncome());
    }

    private HouseholdTax householdTax(ProjectionEngine.PlanCalendar calendar) {
        var plan = calendar.normalized();
        var timeline = Timeline.of(plan.getStartDate(), plan.getTaxpayers());
        var facts = HouseholdTaxFacts.builder()
                .timeline(timeline)
                .events(calendar.events())
                .market(Market.constant(plan.getAssumptions(), timeline.getStartYear()))
                .lawChanges(LawChanges.NONE)
                .pensionSplitting(_ -> plan.getPensionIncomeSplitting())
                .dependants(plan.getDependants())
                .dependantIncomes(DependantIncomes.NONE)
                .supporters(plan.findSupporterIds().map(Set::copyOf).orElse(Set.of()))
                .charitableGiftsByWill(Map.of())
                .decidedAfterRun(HouseholdTaxFacts.decidedAfterRun(timeline, calendar.events(), false))
                .build();
        return new HouseholdTax(taxEngine, personalTaxCalculator, taxRules, facts, _ -> Map.of(), Map.of(), Map.of());
    }
}
