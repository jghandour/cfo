package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.projection.Decisions;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The year's tax requests (CalculatorRequestsChecks) on runs no scenario or benchmark plan makes: a year before a death,
 * a stress case's inflation and a search's pension split.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class CalculatorRequestsTest implements WithAssertions {

    @Autowired
    AutowireCapableBeanFactory beans;

    final JsonMapper json = Json.mapper();

    private CalculatorRequestsChecks checks;

    @BeforeEach
    void checks() {
        checks = beans.createBean(CalculatorRequestsChecks.class);
    }

    /**
     * Donations in the year before a death count up to all of net income: donations-at-death's donor living a year
     * longer, their RRSP drawn the year of the gift, which is more than the limit on their net income.
     */
    @Test
    void theYearBeforeADeath() {
        var plan = (ObjectNode) json.readTree(
                Path.of("src/test/resources/scenarios/projections/estates/donations-at-death/request.json")
                        .toFile());
        ((ObjectNode) plan.withArray("people").get(0)).put("lifeExpectancy", 76);
        var transfer = ((ObjectNode) plan.get("budget")).putArray("transfers").addObject();
        transfer.putObject("amount").put("_type", "FIXED").put("value", 1000000);
        transfer.put("id", "draw")
                .put("frequency", "SINGLE")
                .put("fromAccountId", "rrsp")
                .put("toAccountId", "chequing")
                .set("starts", json.createObjectNode().put("_type", "DATE").put("date", "2026-02-01"));
        checks.theCalculatorsGiveTheTax(json.treeToValue(plan, ProjectionRequest.class), 1);
    }

    /**
     * A will's gifts to charities reach the dying person's final return as their estate's gifts (s. 118.1(1) "total
     * charitable gifts" (c)(i)(C)): the calculator's request gives the tax the projection books, the year of death's
     * with a survivor and alone.
     */
    @Test
    void aGiftByWill() {
        for (var scenario : List.of("gifts-by-will-survivor", "gifts-by-will-carried-back")) {
            var plan = json.readValue(
                    Path.of("src/test/resources/scenarios/projections/estates/" + scenario + "/request.json")
                            .toFile(),
                    ProjectionRequest.class);
            checks.theCalculatorsGiveTheTax(plan, 1);
        }
    }

    /** A stress case's path: inflation with a rate of its own each year, rising and falling. */
    @Test
    void aStressCasesInflation() {
        var plan = json.readValue(
                Path.of("src/test/resources/benchmark/corporate-couple.json").toFile(), ProjectionRequest.class);
        var rates = new LinkedHashMap<Year, Rate>();
        for (int year = 2020; year <= 2120; year++) {
            rates.put(Year.of(year), Rate.of(year % 3 == 0 ? "-0.01" : year % 3 == 1 ? "0.045" : "0.02"));
        }
        checks.theCalculatorsGiveTheTax(
                plan,
                5,
                RunInputs.builder().market(Markets.path(rates, Map.of())).build());
    }

    /** A stress path's computed 16-decimal yearly inflation rates survive JSON round-trip unchanged. */
    @Test
    void aHistoricalStressPathsInflation() {
        var plan = json.readValue(
                Path.of("src/test/resources/benchmark/corporate-couple.json").toFile(), ProjectionRequest.class);
        var rates = new LinkedHashMap<Year, Rate>();
        for (int year = 2020; year <= 2120; year++) {
            int denominator = 23 + (year % 17);
            BigDecimal sign = year % 4 == 0 ? BigDecimal.ONE.negate() : BigDecimal.ONE;
            rates.put(Year.of(year), Rate.of(sign.divide(BigDecimal.valueOf(denominator), Money.MC)));
        }
        checks.theCalculatorsGiveTheTax(
                plan,
                5,
                RunInputs.builder().market(Markets.path(rates, Map.of())).build());
    }

    /** A search's pension split, decided for every year: half of what the first taxpayer may move. */
    @Test
    void aDecidedPensionSplit() {
        var plan = json.readValue(
                Path.of("src/main/resources/ui/planning/example.json").toFile(), ProjectionRequest.class);
        var split = PensionSplitting.ShareOfTheMaximum.builder()
                .pensionerId(plan.getTaxpayers().getFirst().getId())
                .share(Rate.of("0.5"))
                .build();
        var splits = new LinkedHashMap<Year, PensionSplitting>();
        for (int year = 2020; year <= 2120; year++) {
            splits.put(Year.of(year), split);
        }
        checks.theCalculatorsGiveTheTax(
                plan,
                5,
                RunInputs.of(Decisions.PLAN.toBuilder().pensionSplits(splits).build()));
    }
}
