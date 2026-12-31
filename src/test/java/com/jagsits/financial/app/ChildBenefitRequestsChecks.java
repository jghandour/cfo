package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitNormalizer;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/**
 * Each plan's child benefits request (ChildBenefitRequests, what the child benefits page fills from the plan, the
 * mapping the projection makes each recipient's with) against what the plan says: the start's benefit year, the plan's
 * inflation, the first taxpayer's province (the plans' recipients all live there), and the plan's children as it has
 * them; one the calculator takes. And the projection's own use of it: the first July the projection pays (the benefit
 * year whose base year is the plan's first), the same request a year on, on the couple's net incomes of the plan's
 * first year, gives what the projection pays its recipient that July to December, where one recipient is paid, no one
 * dies or separates in the two years and no one has split income in the first (adjusted income isn't the net income the
 * response reports then).
 */
class ChildBenefitRequestsChecks implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    ChildBenefitCalculator calculator;

    @Autowired
    ChildBenefitNormalizer normalizer;

    final JsonMapper json = Json.mapper();

    /** The plans it checks: those with children. */
    static boolean hasChildren(PlanCase plan) {
        try {
            return Files.readString(plan.file()).contains("\"DEPENDANT\"");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    void theMappedRequestIsThePlans(PlanCase plan) {
        var request = plan.request();
        var mapped = mapped(plan);
        assertThat(normalizer.normalize(mapped)).isEqualTo(mapped);
        var start = startDate(request);
        Taxpayer first = request.getTaxpayers().getFirst();
        assertThat(mapped.findBenefitYear()).contains(BenefitYear.of(YearMonth.from(start)));
        assertThat(mapped.getInflationRate()).isEqualTo(request.getAssumptions().getInflationRate());
        assertThat(mapped.getProvince()).isEqualTo(first.findProvince(start).orElse(Province.DEFAULT));
        assertThat(mapped.getNetIncome()).isEqualTo(Money.ZERO);
        mapped.findSpouse()
                .ifPresent(spouse -> assertThat(spouse.getNetIncome()).isEqualTo(Money.ZERO));
        var dependants = request.getDependants();
        var months = mapped.findBenefitYear().orElseThrow().months();
        assertThat(mapped.getChildren())
                .allSatisfy(child -> assertThat(dependants).anySatisfy(d -> {
                    assertThat(d.getBirthDate()).isEqualTo(child.getBirthDate());
                    assertThat(d.getName()).isEqualTo(child.getName());
                    assertThat(d.isDisabilityTaxCredit()).isEqualTo(child.isDisabilityTaxCredit());
                    assertThat(months.stream().anyMatch(m -> MonthPeriod.anyCovers(d.getSharedCustody(), m)))
                            .isEqualTo(!child.getSharedCustody().isEmpty());
                }));
    }

    void theMappedRequestGivesWhatTheProjectionPays(PlanCase plan) {
        var request = plan.request();
        var projected = plan.projectionTree();
        var years = projected.path("years");
        if (years.size() < 2) {
            return;
        }
        var people = request.getTaxpayers();
        if (!sameHousehold(years.path(0), years.path(1), people.size()) || splitsIncome(years.path(0))) {
            return;
        }
        Year firstYear = Year.from(
                LocalDate.parse(projected.path("summary").path("startDate").asString()));
        // The mapped request is the first recipient's: compared where one recipient is paid that year.
        var recipients = years.path(1).path("household").path("childBenefits");
        if (recipients.size() > 1) {
            return;
        }
        var recipient = recipients.propertyNames().stream().findFirst().map(PersonId::of);
        Money income = people.stream()
                .filter(p -> recipient
                        .map(r -> r.equals(p.getId())
                                || cohabitJulyToDecember(request, r, p.getId(), firstYear.plusYears(1)))
                        .orElse(true))
                .map(p -> years.path(0)
                        .path("household")
                        .path("taxes")
                        .path(p.getId().value())
                        .path("nominal")
                        .path("netIncome"))
                .map(n -> n.isMissingNode() ? Money.ZERO : Money.of(n.decimalValue()))
                .collect(Money.summing());
        // The recipient's and their cohabiting spouse's in the months compared (ITA s. 122.6 "adjusted income"), the
        // same both years, as the recipient's own.
        var later = mapped(plan).toBuilder()
                .benefitYear(BenefitYear.starting(firstYear.plusYears(1)))
                .netIncome(income)
                .spouse(null)
                .maritalStatusChanges(List.of())
                .build();
        var benefits = calculator.calculate(later);
        var differences = new ArrayList<String>();
        JsonNode paid =
                recipients.valueStream().findFirst().map(r -> r.path("nominal")).orElseGet(MissingNode::getInstance);
        for (var program : new String[] {"canadaChildBenefit", "childDisabilityBenefit", "provincialChildBenefit"}) {
            Money julyToDecember = benefits.months().subList(0, 6).stream()
                    .map(m -> switch (program) {
                        case "canadaChildBenefit" -> m.monthly().canadaChildBenefit();
                        case "childDisabilityBenefit" -> m.monthly().childDisabilityBenefit();
                        default -> m.monthly().provincialChildBenefit();
                    })
                    .collect(Money.summing());
            BigDecimal calculated = julyToDecember.amount();
            BigDecimal projection = paid.path(program).isMissingNode()
                    ? BigDecimal.ZERO
                    : paid.path(program).decimalValue();
            if (calculated.compareTo(projection) != 0) {
                differences.add(program + ": the calculator " + calculated + ", the projection " + projection);
            }
        }
        assertThat(differences).isEmpty();
    }

    /**
     * The plan's start, the tests' clock's day where it gives none (FixedClockBeanConfig), as the projection resolves
     * it.
     */
    private LocalDate startDate(ProjectionRequest request) {
        return LocalDate.parse(json.valueToTree(engine.project(request, false))
                .path("summary")
                .path("startDate")
                .asString());
    }

    private ChildBenefitRequest mapped(PlanCase plan) {
        return requireNonNull(plan.calculatorRequests(null).childBenefits());
    }

    private static boolean sameHousehold(JsonNode year, JsonNode next, int taxpayers) {
        return year.path("household").path("taxes").size() == taxpayers
                && next.path("household").path("taxes").size() == taxpayers
                && !year.path("survivor").asBoolean(false)
                && !next.path("survivor").asBoolean(false);
    }

    /**
     * A union of the two from before July of the year to after its December: the cohabiting spouse whose income is in
     * the adjusted income for each month compared (ITA s. 122.6 "adjusted income", s. 122.62(5), (6): from the month
     * after a union or a separation). With no union given, the plan's two taxpayers are a couple throughout.
     */
    private static boolean cohabitJulyToDecember(
            ProjectionRequest request, PersonId first, PersonId second, Year year) {
        LocalDate july = year.atMonth(7).atDay(1);
        LocalDate yearEnd = year.atMonth(12).atEndOfMonth();
        var unions = request.getRelationships().stream()
                .flatMap(r -> Relationship.findUnion(r).stream())
                .filter(union -> union.getPersonIds().containsAll(List.of(first, second)))
                .toList();
        return unions.isEmpty()
                || unions.stream()
                        .filter(union -> union.findStartDate()
                                .map(start -> start.isBefore(july))
                                .orElse(true))
                        .anyMatch(union -> union.findEndDate()
                                .map(end -> end.isAfter(yearEnd))
                                .orElse(true));
    }

    /** Split income (TOSI) is in adjusted income but not net income (ITA s. 20(1)(ww)). */
    private static boolean splitsIncome(JsonNode year) {
        return year.toString().contains("splitIncome");
    }
}
