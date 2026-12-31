package com.jagsits.financial.app;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.CalculatorRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.projection.YearProjection;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A year's tax requests (what the plan page opens the calculators on) give the year's tax: through the personal tax
 * calculator every person's is the projection's to the cent, through the corporate one every corporation's; and each
 * calculator's whole response the same, exactly, from the JSON of its request (a corporation's winding-up and its
 * return as assessed too). Two who aren't a couple come from the
 * scenarios (spousal-attribution-separation-year); a stress case's inflation and a search's pension split from runs of
 * their own (CalculatorRequestsTest).
 */
class CalculatorRequestsChecks implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    FromPlan fromPlan;

    @Autowired
    PersonalTaxCalculator calculator;

    @Autowired
    CorporateTaxCalculator corporateCalculator;

    final JsonMapper json = Json.mapper();

    /** The first year, every fifth after it and the last: the example and benchmark plans, the local plan. */
    void theCalculatorsGiveTheYearsTax(PlanCase plan) {
        theCalculatorsGiveTheTax(plan, 5);
    }

    /** Every year: the scenarios are a few years each, and between them reach the cases a plan can make. */
    void theCalculatorsGiveEveryScenarioYearsTax(PlanCase plan) {
        theCalculatorsGiveTheTax(plan, 1);
    }

    void theCalculatorsGiveTheTax(ProjectionRequest request, int every) {
        theCalculatorsGiveTheTax(request, every, RunInputs.PLAN);
    }

    private void theCalculatorsGiveTheTax(PlanCase plan, int every) {
        theCalculatorsGiveTheTax(plan.projection(), plan.calculatorRequestsOfEachYear(), every);
    }

    void theCalculatorsGiveTheTax(ProjectionRequest request, int every, RunInputs inputs) {
        theCalculatorsGiveTheTax(
                engine.project(request, inputs, false), fromPlan.calculatorRequestsOfEachYear(request, inputs), every);
    }

    private void theCalculatorsGiveTheTax(
            ProjectionResponse projection, Map<Year, CalculatorRequests> ofEachYear, int every) {
        var years = projection.years();
        var differences = new ArrayList<String>();
        for (int i = 0; i < years.size(); i++) {
            if (i % every != 0 && i != years.size() - 1) {
                continue;
            }
            var year = years.get(i);
            var requests = requireNonNull(ofEachYear.get(year.year()));
            personal(year, requests.personalTax(), differences);
            corporate(year, requests.corporateTax(), false, differences);
            if (requests.secondYearCorporateTax() != null) {
                for (var second : requests.secondYearCorporateTax()) {
                    corporate(year, second, true, differences);
                }
            }
        }
        assertThat(differences).isEmpty();
    }

    private void personal(YearProjection year, @Nullable PersonalTaxRequest request, List<String> differences) {
        assertThat(request).as("%s's request", year.year()).isNotNull();
        var direct = calculator.calculate(requireNonNull(request));
        var sent = calculator.calculate(
                Json.mapper().readValue(Json.mapper().writeValueAsString(request), PersonalTaxRequest.class));
        direct.people().forEach((person, p) -> {
            var expected =
                    getRequired(year.household().taxes(), person).nominal().totalTax();
            var exact = p.tax().totalTax();
            var rounded = getRequired(sent.people(), person).tax().totalTax();
            var line = "%s %s: %s, the calculator %s, from JSON %s"
                    .formatted(year.year(), person, expected, exact, rounded);
            if (!expected.minus(exact).isZero() || !exact.minus(rounded).isZero()) {
                differences.add(line);
            }
            // The province's refundable credits are off the balance, not the tax (Ontario's CARE credit reads the
            // spouse's income): held on their own.
            var expectedCredits = getRequired(year.household().taxes(), person)
                    .nominal()
                    .provincial()
                    .refundableCredits();
            var credits = p.tax().provincial().refundableCredits();
            if (!expectedCredits.minus(credits).isZero()) {
                differences.add("%s %s: refundable credits %s, the calculator %s"
                        .formatted(year.year(), person, expectedCredits, credits));
            }
        });
        var whole = new ArrayList<String>();
        differ(json.valueToTree(direct), json.valueToTree(sent), year.year() + "", whole);
        differences.addAll(whole);
    }

    private void corporate(
            YearProjection year, @Nullable CorporateTaxRequest request, boolean secondYear, List<String> differences) {
        if (year.corporations().isEmpty()) {
            assertThat(request).isNull();
            return;
        }
        assertThat(request).as("%s's request", year.year()).isNotNull();
        var direct = corporateCalculator.calculate(requireNonNull(request));
        var sent = corporateCalculator.calculate(
                Json.mapper().readValue(Json.mapper().writeValueAsString(request), CorporateTaxRequest.class));
        var requestRows = requireNonNull(request).getCorporations().stream()
                .collect(Collectors.toMap(CorporateTaxYear::getId, r -> r, (a, _) -> a));
        year.corporations().forEach((id, corporation) -> {
            var nominal = corporation.nominal();
            if (secondYear) {
                var requested = requestRows.get(id);
                if (nominal.findEarlierYear().isEmpty()
                        || requested == null
                        || !requested.findTaxYearEnd().equals(Optional.of(nominal.taxYearEnd()))) {
                    return;
                }
            }
            var row = secondYear ? nominal : nominal.findEarlierYear().orElse(nominal);
            var expected = row.tax().netTax();
            var exact = getRequired(direct.corporations(), id).netTax();
            var rounded = getRequired(sent.corporations(), id).netTax();
            if (!expected.minus(exact).isZero() || !exact.minus(rounded).isZero()) {
                differences.add("%s %s: %s, the calculator %s, from JSON %s"
                        .formatted(year.year(), id, expected, exact, rounded));
            }
        });
        var whole = new ArrayList<String>();
        differ(json.valueToTree(direct), json.valueToTree(sent), year.year() + "", whole);
        differences.addAll(whole);
    }

    /** A number, or an amount left out because it is nil. */
    private static boolean number(JsonNode node) {
        return node.isNumber() || node.isMissingNode();
    }

    private static BigDecimal amount(JsonNode node) {
        return node.isMissingNode() ? BigDecimal.ZERO : node.decimalValue();
    }

    /** Where the two responses differ: another shape, or a number by any amount. */
    private static void differ(JsonNode direct, JsonNode sent, String path, List<String> differences) {
        if (direct.isObject() && sent.isObject()) {
            var names = new TreeSet<String>();
            direct.propertyNames().forEach(names::add);
            sent.propertyNames().forEach(names::add);
            names.forEach(name -> differ(direct.path(name), sent.path(name), path + "." + name, differences));
        } else if (direct.isArray() && sent.isArray() && direct.size() == sent.size()) {
            for (int i = 0; i < direct.size(); i++) {
                differ(direct.get(i), sent.get(i), path + "[" + i + "]", differences);
            }
        } else if (number(direct) && number(sent)) {
            if (amount(direct).compareTo(amount(sent)) != 0) {
                differences.add("%s: %s, from JSON %s".formatted(path, direct, sent));
            }
        } else if (!direct.equals(sent)) {
            differences.add("%s: %s, from JSON %s".formatted(path, direct, sent));
        }
    }
}
