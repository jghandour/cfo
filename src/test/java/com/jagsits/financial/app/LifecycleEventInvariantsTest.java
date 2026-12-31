package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.YearProjection;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.function.Consumer;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lifecycle-event invariant suite ({@code docs/testing.md}, Structural rules).
 *
 * <p>Exercises the four high-risk multi-year / cross-entity lifecycles (death, separation, short / non-Dec-31 corporate
 * fiscal years, and mid-life opening balances) through {@link ProjectionInvariantsChecks} and {@link SharedRuns},
 * sharing the suite's Spring context while asserting each lifecycle's concrete domain outcomes.
 */
@SpringBootTest(
        classes = {
            CfoApplication.class,
            SharedRuns.class,
            TosiRequestsChecks.Recording.class,
            SpousalAttributionRequestsChecks.Recording.class,
            ProbateRequestsChecks.Recording.class,
            CapitalPropertyRequestsChecks.Recording.class,
            ProjectionInvariantsChecks.Recording.class
        },
        properties = {"springdoc.api-docs.enabled=true", "spring.ai.mcp.server.enabled=true"})
class LifecycleEventInvariantsTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/projections");

    private final JsonMapper json = Json.mapper();

    @Autowired
    ProjectionEngine engine;

    @Autowired
    FromPlan fromPlan;

    @Autowired
    ApplicationContext context;

    @Test
    void adultDeathTransitionsToSurvivorAndRemovesDeceasedFromLaterYears() {
        runLifecycle("household/couple-survivor", plan -> {
            var response = plan.projection();
            var years = response.years();
            var p1 = PersonId.of("p1");
            var p2 = PersonId.of("p2");

            assertThat(years).hasSize(5);
            assertThat(years.stream().map(YearProjection::year).toList())
                    .containsExactly(Year.of(2026), Year.of(2027), Year.of(2028), Year.of(2029), Year.of(2030));

            var beforeDeath = years.stream().filter(y -> !y.survivor()).toList();
            var afterDeath = years.stream().filter(YearProjection::survivor).toList();
            assertThat(beforeDeath).hasSize(3);
            assertThat(afterDeath).hasSize(2);
            assertThat(beforeDeath).allSatisfy(y -> {
                assertThat(y.ages()).containsOnlyKeys(p1, p2);
                assertThat(y.household().taxes()).containsOnlyKeys(p1, p2);
            });
            assertThat(afterDeath).allSatisfy(y -> {
                assertThat(y.ages()).containsOnlyKeys(p2);
                var p1Tax = y.household().taxes().get(p1).nominal();
                assertThat(p1Tax.taxableIncome()).isEqualTo(Money.ZERO);
                assertThat(p1Tax.totalTax()).isEqualTo(Money.ZERO);
            });

            // Living ($10k x 0.7) + Travel ($4k x 0.5) drops from $14,000 before first death to $9,000 in 2029.
            assertThat(yearOf(years, Year.of(2028)).nominal().flows().spending())
                    .isEqualTo(Money.of(14_000));
            assertThat(yearOf(years, Year.of(2029)).nominal().flows().spending())
                    .isEqualTo(Money.of(9_000));

            var estates = plan.projectionTree().path("summary").path("estates");
            assertThat(estates).hasSize(2);
            assertThat(estates.get(0).path("nominal").path("personId").asString())
                    .isEqualTo("p1");
            assertThat(estates.get(0).path("nominal").path("date").asString()).isEqualTo("2028-12-31");
            assertThat(estates.get(1).path("nominal").path("personId").asString())
                    .isEqualTo("p2");
            assertThat(estates.get(1).path("nominal").path("date").asString()).isEqualTo("2030-12-31");
        });
    }

    @Test
    void separationKeepsBothTaxpayersFilingAcrossSeparationYear() {
        runLifecycle("tax/spouse-amount-separation-year", plan -> {
            var years = plan.projection().years();
            var p1 = PersonId.of("p1");
            var p2 = PersonId.of("p2");

            assertThat(years).hasSize(1);
            var year2026 = years.getFirst();
            assertThat(year2026.year()).isEqualTo(Year.of(2026));
            assertThat(year2026.ages()).containsOnlyKeys(p1, p2);
            assertThat(year2026.household().taxes()).containsOnlyKeys(p1, p2);

            // In the separation year, p1 claims the spouse amount reduced only by p2's pre-separation income.
            var p1Tax = requireNonNull(year2026.household().taxes().get(p1)).nominal();
            var p2Tax = requireNonNull(year2026.household().taxes().get(p2)).nominal();
            assertThat(p1Tax.spouseAmountClaimed()).isTrue();
            assertThat(p1Tax.federalCredits().spouse()).isEqualTo(Money.of(11_452));
            assertThat(p1Tax.provincial().spouseAmount()).isEqualTo(Money.of(7_132));
            assertThat(p1Tax.totalTax()).isEqualTo(Money.of("7453.81"));
            assertThat(p2Tax.spouseAmountClaimed()).isFalse();
            assertThat(p2Tax.totalTax()).isEqualTo(Money.ZERO);
        });
    }

    @Test
    void nonDecemberFiscalYearAndShortClosingYearProduceCorporateTaxYears() {
        runLifecycle("corporations/fiscal-year-closing-second-year", plan -> {
            var years = plan.projection().years();
            var opco = CorporationId.of("opco");
            var holdco = CorporationId.of("holdco");

            assertThat(years).hasSize(2);

            var y2026 = yearOf(years, Year.of(2026));
            var opco2026 = requireNonNull(y2026.corporations().get(opco)).nominal();
            var holdco2026 = requireNonNull(y2026.corporations().get(holdco)).nominal();
            assertThat(opco2026.taxYearEnd()).isEqualTo(LocalDate.parse("2026-06-30"));
            assertThat(opco2026.earlierYear()).isNull();
            assertThat(opco2026.tax().payments().balanceDue().dueDate()).isEqualTo(LocalDate.parse("2026-09-30"));
            assertThat(opco2026.tax().totalTax()).isEqualTo(Money.of(24_400));
            assertThat(holdco2026.tax().totalTax()).isEqualTo(Money.of(70_204));

            // In 2027, OpCo closes on Sept 30 after its regular June 30 year-end, creating two T2 years in 2027.
            var y2027 = yearOf(years, Year.of(2027));
            var opco2027 = requireNonNull(y2027.corporations().get(opco)).nominal();
            var earlier = requireNonNull(opco2027.earlierYear());
            assertThat(earlier.taxYearStart()).isEqualTo(LocalDate.parse("2026-07-01"));
            assertThat(earlier.taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
            assertThat(earlier.tax().payments().lastYearBalanceDue().dueDate())
                    .isEqualTo(LocalDate.parse("2026-09-30"));

            assertThat(opco2027.taxYearStart()).isEqualTo(LocalDate.parse("2027-07-01"));
            assertThat(opco2027.taxYearEnd()).isEqualTo(LocalDate.parse("2027-09-30"));
            assertThat(opco2027.activeBusinessIncome()).isEqualTo(Money.of("50410.96"));
            assertThat(opco2027.tax().payments().balanceDue().dueDate()).isEqualTo(LocalDate.parse("2027-11-30"));
        });
    }

    @Test
    void midLifeOpeningCarryForwardsFlowIntoFirstProjectedYear() {
        runLifecycle("tax/opening-carry-forwards", plan -> {
            var years = plan.projection().years();
            var p1 = PersonId.of("p1");

            assertThat(years).hasSize(1);
            var firstYear = years.getFirst();
            assertThat(firstYear.year()).isEqualTo(Year.of(2026));

            // Harvested ($20k) + deemed at death ($30k) = $25k taxable capital gains, reduced by $3k opening 2025 loss.
            var p1Tax = requireNonNull(firstYear.household().taxes().get(p1)).nominal();
            assertThat(p1Tax.taxableCapitalGains()).isEqualTo(Money.of(25_000));
            assertThat(p1Tax.netCapitalLossDeduction()).isEqualTo(Money.of(3_000));
            assertThat(p1Tax.taxableIncome()).isEqualTo(Money.of(22_000));
            assertThat(p1Tax.netCapitalLosses()).isEmpty();

            // Opening $1,000 balance owing is settled alongside 2026 tax.
            assertThat(firstYear.nominal().taxSettled()).isGreaterThanOrEqualTo(Money.of(1_000));
            assertThat(firstYear.nominal().taxSettled().plus(firstYear.nominal().taxOwing()))
                    .isEqualTo(p1Tax.totalTax().plus(Money.of(1_000)));
        });
    }

    private void runLifecycle(String relativeScenario, Consumer<PlanCase> assertions) {
        var plan = new PlanCase(
                PlanCase.Kind.SCENARIO,
                relativeScenario,
                SCENARIOS.resolve(relativeScenario).resolve("request.json"),
                engine,
                fromPlan,
                json);
        try {
            var checks = context.getAutowireCapableBeanFactory().createBean(ProjectionInvariantsChecks.class);
            var reaching =
                    checks.invariants().stream().filter(i -> i.reaches(plan)).toList();
            assertThat(reaching).isNotEmpty();
            for (var invariant : reaching) {
                checks.holds(invariant, plan);
            }
            assertions.accept(plan);
        } finally {
            plan.forget();
        }
    }

    private static YearProjection yearOf(List<YearProjection> years, Year year) {
        return years.stream()
                .filter(y -> y.year().equals(year))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No year " + year));
    }
}
