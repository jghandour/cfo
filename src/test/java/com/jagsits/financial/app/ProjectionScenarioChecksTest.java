package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.ThrowingConsumer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the projection says about every plan the scenarios and the benchmark give (and the local plan, if there is
 * one), each checked on one projection of it: the plan's requests to the calculators against what the plan says and
 * what the projection paid, the plan normalized twice, its outcome, its corporations' pools. A dynamic test for each
 * plan and each check that reaches it, named by both, so a failure says which. A check lives beside its calculator's
 * concern, in a class named for it ({@code *Checks}); {@link PlanCase} keeps what more than one of them needs of a
 * plan, worked out once.
 *
 * <p>{@code -Dprojections.only=<path>[,<path>]} runs only the plans whose path (a topic, a scenario, a benchmark's
 * file) contains one of them, as {@code ScenarioTest}'s {@code scenarios.only} does for the scenarios (this class runs
 * them all then, its shards none).
 *
 * <p>The plans are dealt round robin to {@link #SHARDS} classes, this one and {@code ProjectionScenarioChecksShard1Test}
 * and on, so the test JVMs run them side by side: one class's dynamic tests run in a row in one JVM, and this was the
 * longest of the suite by far. A shard's coverage check (the CPP comparison reaching the plans it is for) runs over
 * its own plans.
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
class ProjectionScenarioChecksTest {

    private static final String[] ONLY = Arrays.stream(
                    System.getProperty("projections.only", "").split(","))
            .filter(s -> !s.isBlank())
            .toArray(String[]::new);

    private static final Path CORPORATE = Path.of("src/test/resources/benchmark/corporate-couple.json");
    private static final List<Path> BENCHMARKS = List.of(
            Path.of("src/main/resources/ui/planning/example.json"),
            CORPORATE,
            Path.of("src/test/resources/benchmark/corporate-couple-june.json"),
            Path.of("src/test/resources/benchmark/large-family.json"));
    private static final Path LOCAL = Path.of("plans/local-plan.json");

    /** The classes the plans are dealt to: this one (shard 0) and its subclasses. */
    static final int SHARDS = 8;

    private @Nullable CppRequestsChecks cppChecks;

    private @Nullable ProjectionInvariantsChecks invariantsChecks;

    private record Check(String name, Predicate<PlanCase> reaches, ThrowingConsumer<PlanCase> run) {}

    @Autowired
    ProjectionEngine engine;

    @Autowired
    FromPlan fromPlan;

    @Autowired
    ApplicationContext context;

    final JsonMapper json = Json.mapper();

    /** Every shard has its class, taking its own number: a lost one would leave its plans unchecked. */
    @Test
    void everyShardHasItsClass() throws ReflectiveOperationException {
        for (int i = 1; i < SHARDS; i++) {
            var type =
                    Class.forName(ProjectionScenarioChecksTest.class.getName().replace("Test", "Shard" + i + "Test"));
            var shard =
                    (ProjectionScenarioChecksTest) type.getDeclaredConstructor().newInstance();
            assertThat(shard.shard()).isEqualTo(i);
        }
    }

    /** Which of the {@link #SHARDS} this class's plans are. */
    int shard() {
        return 0;
    }

    @TestFactory
    Stream<DynamicTest> everyCheckOnEveryPlan() throws IOException {
        var checks = checks();
        var plans = mine(plans().toList());
        var tests = plans.stream().flatMap(plan -> testsOf(plan, checks));
        if (ONLY.length > 0) {
            return tests;
        }
        // Where every plan ran (in the shards of one run, together), the CPP comparison reached at least one of each
        // kind it's there for and each invariant found its least. The shards of a run share a directory named for the
        // Maven run's start (the pom's test.run.id).
        var found = Path.of(
                "target",
                "shards-found",
                System.getProperty(
                        "test.run.id",
                        "alone-" + ManagementFactory.getRuntimeMXBean().getStartTime()));
        return Stream.concat(
                tests,
                Stream.of(
                        dynamicTest(
                                "CPP paid - reached the plans it is for",
                                () -> requireNonNull(cppChecks)
                                        .theShardsReachedThePlansItsFor(found.resolve("cpp"), shard(), SHARDS)),
                        dynamicTest(
                                "Invariants - each found its least",
                                () -> requireNonNull(invariantsChecks)
                                        .theShardsFoundTheLeast(found.resolve("invariants"), shard(), SHARDS))));
    }

    /** The plan's tests, a check each; the last lets go of the plan's run, so a shard holds one plan's at a time. */
    private static Stream<DynamicTest> testsOf(PlanCase plan, List<Check> checks) {
        var reaching =
                checks.stream().filter(check -> check.reaches().test(plan)).toList();
        return IntStream.range(0, reaching.size()).mapToObj(i -> {
            var check = reaching.get(i);
            boolean last = i == reaching.size() - 1;
            return dynamicTest(plan.label() + " - " + check.name(), () -> {
                try {
                    run(check, plan);
                } finally {
                    if (last) {
                        plan.forget();
                    }
                }
            });
        });
    }

    /**
     * The plans of this shard: all of them for shard 0, none for the others, when {@code projections.only} chose.
     * Ordered heaviest first and dealt snake-order across shards so the slowest plans never stack on one shard.
     */
    private List<PlanCase> mine(List<PlanCase> all) {
        if (ONLY.length > 0) {
            return shard() == 0 ? all : List.of();
        }
        var ordered = new ArrayList<>(all);
        ordered.sort(Comparator.comparingInt(ProjectionScenarioChecksTest::weight)
                .reversed()
                .thenComparing(PlanCase::label));
        return IntStream.range(0, ordered.size())
                .filter(i -> {
                    int row = i / SHARDS;
                    int col = i % SHARDS;
                    int target = (row & 1) == 0 ? col : (SHARDS - 1 - col);
                    return target == shard();
                })
                .mapToObj(ordered::get)
                .toList();
    }

    private static int weight(PlanCase plan) {
        if (plan.label().equals(GiftsByWillChecks.LAST_DEATH_WITH_SHARES)) {
            return Integer.MAX_VALUE;
        }
        if (plan.label().contains("two-deaths-in-a-year-with-shares")) {
            return Integer.MAX_VALUE - 1;
        }
        if (plan.label().contains("gift") && plan.label().contains("shares")) {
            return 1_000_000;
        }
        try {
            long bytes = Files.size(plan.file());
            return (int) Math.min(bytes, 999_999);
        } catch (IOException e) {
            return 0;
        }
    }

    /** Surefire's report names a dynamic test by its number: a failure says which plan and check in its message. */
    private static void run(Check check, PlanCase plan) throws Throwable {
        try {
            check.run().accept(plan);
        } catch (Throwable e) {
            throw new AssertionError(plan.label() + " - " + check.name() + ": " + e.getMessage(), e);
        }
    }

    private List<Check> checks() {
        var factory = context.getAutowireCapableBeanFactory();
        var normalizedTwice = create(factory, NormalizedTwiceChecks.class);
        var outcome = create(factory, ProjectionOutcomeChecks.class);
        var pools = create(factory, CorporatePoolsChecks.class);
        var cdaRoom = create(factory, CdaRoomChecks.class);
        var valid = create(factory, CalculatorRequestsValidChecks.class);
        var calculators = create(factory, CalculatorRequestsChecks.class);
        var gis = create(factory, GisRequestsChecks.class);
        var rrsp = create(factory, RrspRequestsChecks.class);
        var payroll = create(factory, PayrollRequestsChecks.class);
        var hst = create(factory, HstRequestsChecks.class);
        var withdrawalLimits = create(factory, WithdrawalLimitsRequestsChecks.class);
        var estateIncomeTax = create(factory, EstateIncomeTaxRequestsChecks.class);
        var salesTaxCredits = create(factory, SalesTaxCreditRequestsChecks.class);
        var propertyAtDeath = create(factory, PropertyAtDeathRequestsChecks.class);
        var cpp = create(factory, CppRequestsChecks.class);
        var tosi = create(factory, TosiRequestsChecks.class);
        var spousalAttribution = create(factory, SpousalAttributionRequestsChecks.class);
        var probate = create(factory, ProbateRequestsChecks.class);
        var childBenefits = create(factory, ChildBenefitRequestsChecks.class);
        var sharesAtDeath = create(factory, SharesAtDeathRequestsChecks.class);
        var capitalProperty = create(factory, CapitalPropertyRequestsChecks.class);
        var personalTax = create(factory, PersonalTaxRequestsChecks.class);
        var invariants = create(factory, ProjectionInvariantsChecks.class);
        var outputSchema = create(factory, ProjectionOutputSchemaChecks.class);
        var giftsByWill = new GiftsByWillChecks();
        var expectedFigures = new ExpectedFiguresChecks(json);

        Predicate<PlanCase> valids = PlanCase::isValidScenarioOrBenchmark;
        var checks = new ArrayList<Check>();
        checks.add(new Check(
                "NormalizedTwice",
                plan -> plan.kind() == PlanCase.Kind.SCENARIO && !plan.topic().equals("validation"),
                normalizedTwice::changesNothing));
        checks.add(new Check(
                "Expected figures", ExpectedFiguresChecks::hasExpected, expectedFigures::matchTheWorkedFigures));
        checks.add(new Check("ProjectionOutcome", valids, outcome::sameAsTheResponse));
        checks.add(new Check("CorporatePools", valids, pools::payoutsStayWithinThePools));
        checks.add(new Check("CdaRoom", valids, cdaRoom::theQuotedRoomAgreesWithTheReturn));
        checks.add(new Check("CalculatorRequestsValid", valids, valid::everyMappedRequestIsOneTheCalculatorTakes));
        checks.add(new Check(
                "CalculatorRequests years' tax",
                plan -> plan.kind() != PlanCase.Kind.SCENARIO,
                calculators::theCalculatorsGiveTheYearsTax));
        checks.add(new Check(
                "CalculatorRequests every scenario year's tax",
                PlanCase::isValidScenario,
                calculators::theCalculatorsGiveEveryScenarioYearsTax));
        checks.add(new Check("GIS request", valids, gis::theMappedRequestIsThePlans));
        checks.add(new Check("RRSP opening room", valids, rrsp::theMappedRequestGivesTheProjectionsOpeningRoom));
        checks.add(new Check("RRSP repayment plans", valids, rrsp::theMappedRequestCarriesTheRepaymentPlans));
        checks.add(new Check("Payroll request", valids, payroll::theMappedRequestIsThePlans));
        checks.add(new Check("HST request", valids, hst::theMappedRequestIsThePlansAndGivesTheProjectionsHst));
        checks.add(new Check(
                "Withdrawal limits minimum", valids, withdrawalLimits::theMappedRequestGivesTheProjectionsMinimum));
        checks.add(new Check(
                "Estate income tax trust year",
                PlanCase::isValidScenario,
                estateIncomeTax::theMappedRequestIsThePlansTrustYear));
        checks.add(new Check("Sales tax credits request", valids, salesTaxCredits::theMappedRequestIsThePlans));
        checks.add(new Check(
                "Sales tax credits paid", valids, salesTaxCredits::theMappedRequestGivesWhatTheProjectionPays));
        checks.add(new Check(
                "Property at death", valids, propertyAtDeath::theMappedRequestIsThePlansAtTheProjectionsDeath));
        checks.add(new Check("CPP request", valids, cpp::theMappedRequestIsThePlans));
        checks.add(new Check("CPP paid", valids, cpp::theMappedRequestGivesWhatTheProjectionPays));
        Predicate<PlanCase> withChildren = plan -> valids.test(plan) && ChildBenefitRequestsChecks.hasChildren(plan);
        checks.add(new Check("Child benefits request", withChildren, childBenefits::theMappedRequestIsThePlans));
        checks.add(new Check(
                "Child benefits paid", withChildren, childBenefits::theMappedRequestGivesWhatTheProjectionPays));
        checks.add(new Check(
                "Shares at death",
                plan -> plan.kind() == PlanCase.Kind.BENCHMARK
                        || (plan.isValidScenario() && plan.label().startsWith("estates/shares-at-death")),
                sharesAtDeath::theRequestGivesTheProjectionsTaxOnTheShares));
        checks.add(new Check(
                "Shares at a first death, nothing elected",
                plan -> plan.isValidScenario() && plan.topic().equals("estates"),
                sharesAtDeath::theSpousesCostWithNothingElectedIsTheCalculators));
        checks.add(new Check("TOSI request", valids, tosi::theProjectionAsksThePlansFacts));
        checks.add(
                new Check("Spousal attribution request", valids, spousalAttribution::theProjectionAsksThePlansFacts));
        checks.add(new Check("Probate asked by kind", valids, probate::theProjectionAsksThePlansEstateByKind));
        checks.add(new Check("Probate grant dates", valids, probate::thePagesRequestDatesTheGrantAsTheProjection));
        checks.add(new Check(
                "Capital property Schedule 6 filed", valids, capitalProperty::eachT2FilesTheCalculatorsSchedule6));
        checks.add(new Check(
                "Capital property T3 Schedule 1 filed", valids, capitalProperty::eachT3FilesTheCalculatorsSchedule1));
        checks.add(new Check(
                "Personal tax gifts made by the dying",
                plan -> valids.test(plan) && PersonalTaxRequestsChecks.hasGifts(plan),
                personalTax::eachDyingPersonsGiftsAreThePlans));
        // The local plan too: its books keep the identities as any plan's do.
        Predicate<PlanCase> projected = plan -> valids.test(plan) || plan.kind() == PlanCase.Kind.LOCAL;
        checks.add(new Check("MCP output schema", projected, outputSchema::theResponseConformsToTheMcpOutputSchema));
        for (var invariant : invariants.invariants()) {
            checks.add(new Check(
                    "Invariant " + invariant.name(),
                    plan -> projected.test(plan) && invariant.reaches(plan),
                    plan -> invariants.holds(invariant, plan)));
        }
        checks.add(new Check(
                "Dependant's dividends over two years",
                plan -> plan.label().equals(ProjectionInvariantsChecks.CHILD_DIVIDEND),
                invariants::aDependantsDividendsOverTwoYearsAreBookedOverThePlan));
        checks.add(new Check(
                "T4 names only its employer's salaries",
                plan -> plan.label().equals(ProjectionInvariantsChecks.OPCO_HOLDCO),
                invariants::aT4NamesOnlyItsEmployersSalaries));
        checks.add(new Check(
                "Gifts by will at the last death",
                plan -> plan.label().equals(GiftsByWillChecks.LAST_DEATH_WITH_SHARES),
                giftsByWill::atTheLastDeathTheEstatePaysTheGiftAndItsT3ClaimsWhatTheReturnsLeave));
        cppChecks = cpp;
        invariantsChecks = invariants;
        return checks;
    }

    private static <T> T create(AutowireCapableBeanFactory factory, Class<T> type) {
        return factory.createBean(type);
    }

    /** Every plan in order. */
    private Stream<PlanCase> plans() throws IOException {
        List<Path> scenarios;
        try (var dirs = ProjectionScenarios.directories()) {
            scenarios = dirs.sorted(Comparator.comparing(Path::toString)).toList();
        }
        var all = new ArrayList<PlanCase>();
        scenarios.forEach(dir -> all.add(new PlanCase(
                PlanCase.Kind.SCENARIO,
                ProjectionScenarios.ROOT.relativize(dir).toString(),
                dir.resolve("request.json"),
                engine,
                fromPlan,
                json)));
        BENCHMARKS.forEach(
                file -> all.add(new PlanCase(PlanCase.Kind.BENCHMARK, file.toString(), file, engine, fromPlan, json)));
        all.add(new PlanCase(
                PlanCase.Kind.BENCHMARK,
                CORPORATE + ", drawn down proportionally",
                CORPORATE,
                plan -> {
                    ((ObjectNode) plan.get("drawdown")).put("split", "PROPORTIONAL");
                    return plan;
                },
                engine,
                fromPlan,
                json));
        if (Files.exists(LOCAL)) {
            all.add(new PlanCase(PlanCase.Kind.LOCAL, LOCAL.toString(), LOCAL, engine, fromPlan, json));
        }
        return all.stream()
                .filter(plan -> ONLY.length == 0 || Arrays.stream(ONLY).anyMatch(plan.label()::contains));
    }
}
