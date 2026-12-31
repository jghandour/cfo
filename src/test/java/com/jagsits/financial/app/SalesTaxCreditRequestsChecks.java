package com.jagsits.financial.app;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditNormalizer;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.UnionRelationship;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each plan's sales tax credits request (SalesTaxCreditRequests, what the page fills from the plan, the mapping the
 * projection makes each claimant's with) against what the plan says: the start's benefit year, the plan's inflation,
 * the first taxpayer as the individual with their province, death, departure from Canada and children, the spouse they
 * have, no income (the page's), their home facts their province's credits ask and no residence amounts (the
 * projection's); one the calculator takes. And the projection's own use: the second year's July, the
 * request for that benefit year on the first year's net incomes gives the first taxpayer's federal July payment, where
 * no one dies, separates or has split income then and they are the federal credit's only claimant.
 */
final class SalesTaxCreditRequestsChecks implements WithAssertions {

    @Autowired
    SalesTaxCreditCalculator calculator;

    @Autowired
    SalesTaxCreditNormalizer normalizer;

    final JsonMapper json = Json.mapper();

    void theMappedRequestIsThePlans(PlanCase plan) {
        var request = plan.request();
        var mapped = mapped(plan);
        var start = LocalDate.parse(
                plan.projectionTree().path("summary").path("startDate").asString());
        Taxpayer first = request.getTaxpayers().getFirst();
        var normalized = normalizer.normalize(mapped);
        assertThat(normalized.getIndividual().getChildren())
                .isEqualTo(mapped.getIndividual().getChildren());
        assertThat(mapped.findBenefitYear()).contains(BenefitYear.of(YearMonth.from(start)));
        assertThat(mapped.getInflationRate()).isEqualTo(request.getAssumptions().getInflationRate());
        var individual = mapped.getIndividual();
        assertThat(individual.getBirthDate()).isEqualTo(first.getBirthDate());
        assertThat(individual.getProvince()).isEqualTo(first.findProvince(start).orElse(Province.DEFAULT));
        assertThat(individual.getNetIncome()).isEqualTo(Money.ZERO);
        var departure = first.findOas().stream()
                .flatMap(oas -> oas.getPeriodsAbroad().stream())
                .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE
                        && p.until().isAfter(Year.from(start).atDay(1)))
                .findFirst();
        assertThat(individual.findLeftCanada()).isEqualTo(departure.map(PeriodAbroad::getFrom));
        assertThat(individual.isSinglePayment()).isEqualTo(first.isProvincialCreditSinglePayment());
        // A home the plan has is the residence's province's part; its amounts the projection's, nil here.
        assertThat(individual.findResidence().flatMap(Residence::findProvincial).isPresent())
                .isEqualTo(first.findProvincialHome().isPresent());
        assertThat(individual.findResidence().stream().flatMap(r -> Stream.of(r.getRent(), r.getPropertyTax())))
                .allSatisfy(amount -> assertThat(amount).isEqualTo(Money.ZERO));
        // The first listed is the one designated of a couple; the spouse's separation is that of their union over the
        // benefit year: formed by its last June, not separated before its base year's end.
        assertThat(mapped.isSpouseDesignated()).isFalse();
        var benefit = BenefitYear.of(YearMonth.from(start));
        var separations = request.getRelationships().stream()
                .filter(r -> r instanceof UnionRelationship)
                .map(r -> (UnionRelationship) r)
                .filter(u -> u.findStartDate()
                        .filter(s ->
                                s.isAfter(benefit.firstMonth().plusMonths(11).atEndOfMonth()))
                        .isEmpty())
                .map(UnionRelationship::findEndDate)
                .flatMap(Optional::stream)
                .filter(end -> !end.isBefore(benefit.startYear().atDay(1)))
                .toList();
        assertThat(mapped.findSeparated()).isEqualTo(separations.stream().findFirst());
        var dependants = request.getDependants();
        assertThat(individual.getChildren())
                .allSatisfy(child -> assertThat(dependants)
                        .anySatisfy(d -> assertThat(d.getBirthDate()).isEqualTo(child.getBirthDate())));
        Year baseYear = BenefitYear.of(YearMonth.from(start)).baseYear();
        // A plan of one person: without a spouse throughout, so a child born by the base year's end is one.
        if (request.getTaxpayers().size() == 1) {
            assertThat(individual.getChildren())
                    .allSatisfy(child -> assertThat(child.isEligibleDependant())
                            .as("%s", child)
                            .isEqualTo(!child.getBirthDate()
                                    .isAfter(baseYear.atMonth(12).atEndOfMonth())));
        }
    }

    void theMappedRequestGivesWhatTheProjectionPays(PlanCase plan) {
        var request = plan.request();
        var projected = plan.projectionTree();
        var years = projected.path("years");
        var people = request.getTaxpayers();
        // A base year reworked after its July pays July to December on the income as then assessed, what the rework
        // redetermines owed with the next balance (docs/model/sales-tax-credits.md), where the year's net income
        // reports the reworked.
        if (years.size() < 2
                || people.size() > 1
                || !request.getDependants().isEmpty()
                || splitsIncome(years)
                || plan.label().contains("superficial-loss-reworked-last-year")) {
            return;
        }
        Taxpayer person = people.getFirst();
        if (years.path(1).path("household").path("taxes").size() != 1) {
            return;
        }
        Year firstYear = Year.from(
                LocalDate.parse(projected.path("summary").path("startDate").asString()));
        var net = years.path(0)
                .path("household")
                .path("taxes")
                .path(person.getId().value())
                .path("nominal")
                .path("netIncome");
        Money income = net.isMissingNode() ? Money.ZERO : Money.of(net.decimalValue());
        SalesTaxCreditsRequest later = mapped(plan).toBuilder()
                .benefitYear(BenefitYear.starting(firstYear.plusYears(1)))
                .individual(mapped(plan).getIndividual().toBuilder()
                        .netIncome(income)
                        .adjustedIncome(income)
                        .build())
                .build();
        var credits = calculator.calculate(later);
        var paid = years.path(1)
                .path("household")
                .path("salesTaxCredits")
                .path(person.getId().value())
                .path("nominal");
        Money julyToDecember = credits
                .months()
                .subList(0, Math.min(6, credits.months().size()))
                .stream()
                .map(m -> m.groceriesAndEssentials().paid())
                .collect(Money.summing());
        BigDecimal projection = paid.path("groceriesAndEssentials").isMissingNode()
                ? BigDecimal.ZERO
                : paid.path("groceriesAndEssentials").decimalValue();
        assertThat(julyToDecember.amount()).as(plan.label()).isEqualByComparingTo(projection);
    }

    private SalesTaxCreditsRequest mapped(PlanCase plan) {
        var mapped = plan.calculatorRequests(null).salesTaxCredits();
        assertThat(mapped).as("the household's sales tax credits request").isNotNull();
        return mapped;
    }

    /** Split income (TOSI) is in adjusted income but not net income (ITA s. 20(1)(ww)). */
    private static boolean splitsIncome(JsonNode years) {
        return years.toString().contains("splitIncome");
    }
}
