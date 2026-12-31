package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static net.javacrumbs.jsonunit.core.ConfigurationWhen.paths;
import static net.javacrumbs.jsonunit.core.ConfigurationWhen.then;
import static net.javacrumbs.jsonunit.core.Option.IGNORING_ARRAY_ORDER;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jagsits.financial.common.testing.ScenarioJson;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Posts each endpoint's wire-contract ({@code wire-contract*}, {@code explained-wire-contract}) and 400/JSON-reader
 * ({@code invalid-*}) scenarios under {@code src/test/resources/scenarios/<endpoint>/<name>} (or
 * {@code projections/<topic>/<name>}) to its endpoint and compares the response with {@code response.json} within
 * {@link #TOLERANCE}, ignoring {@code engine.version}. {@code invalid-*} scenarios expect 400, the rest 200;
 * {@code explained-*} scenarios are posted with {@code explain=true}. {@code -Dscenarios.update=true} rewrites
 * differing {@code response.json} snapshots (for intentional shape or contract changes).
 *
 * <p>Projection hand-checked plans ({@code expected.json} + {@code checked.md}) and input-only plan fixtures
 * ({@code request.json} alone) have no {@code response.json} and are verified by {@code ProjectionScenarioChecksTest}
 * on the shared run instead.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class ScenarioTest implements WithAssertions {

    static final Path SCENARIOS = Path.of("src/test/resources/scenarios");
    private static final boolean UPDATE = Boolean.getBoolean("scenarios.update");
    /** Runs only the scenarios under this path (`-Dscenarios.only=property-at-death`): a calculator's own. */
    private static final String ONLY = System.getProperty("scenarios.only", "");
    /** Amounts are written to the cent and must match; rates and factors to 6 decimals, and files hold them to 4. */
    private static final BigDecimal TOLERANCE = new BigDecimal("0.00005");

    private static final String[] IGNORED = {"engine.version"};

    /**
     * The lists whose order means nothing: errors come from a set; engine.tables is sorted, but the files predate it.
     */
    private static final String[] SETS = {"errors", "engine.tables"};

    private static final Map<String, String> ENDPOINTS = Map.ofEntries(
            Map.entry("projections", "/api/v1/projections"),
            Map.entry("optimizations", "/api/v1/optimizations"),
            Map.entry("optimizations-options", "/api/v1/optimizations/options"),
            Map.entry("optimizations-size", "/api/v1/optimizations/size"),
            Map.entry("optimizations-sweeps", "/api/v1/optimizations/sweeps"),
            Map.entry("simulations-stress", "/api/v1/simulations/stress"),
            Map.entry("calculator-requests", "/api/v1/projections/calculator-requests"),
            Map.entry("band-choices", "/api/v1/projections/band-choices"),
            Map.entry("budget-summary", "/api/v1/budget/summary"),
            Map.entry("investment-summary", "/api/v1/investment/summary"),
            Map.entry("cpp-estimate", "/api/v1/personal/benefit/cpp/estimate"),
            Map.entry("cpp-statement", "/api/v1/personal/benefit/cpp/statement"),
            Map.entry("association", "/api/v1/corporate/association"),
            Map.entry("corporate-tax", "/api/v1/corporate/tax"),
            Map.entry("accounting-reconcile", "/api/v1/accounting/reconcile"),
            Map.entry("accounting-compliance", "/api/v1/accounting/compliance"),
            Map.entry("accounting-gifi", "/api/v1/accounting/gifi"),
            Map.entry("passive-income", "/api/v1/corporate/tax/passive-income"),
            Map.entry("hst", "/api/v1/hst"),
            Map.entry("capital-property", "/api/v1/capital-property"),
            Map.entry("personal-tax", "/api/v1/personal/tax"),
            Map.entry("spousal-attribution", "/api/v1/personal/spousal-attribution"),
            Map.entry("shareholder-debts", "/api/v1/personal/shareholder-debts"),
            Map.entry("probate", "/api/v1/estate/probate"),
            Map.entry("land-transfer-tax", "/api/v1/real-property/land-transfer-tax"),
            Map.entry("real-property", "/api/v1/real-property"),
            Map.entry("estate-income-tax", "/api/v1/estate/income-tax"),
            Map.entry("shares-at-death", "/api/v1/estate/shares-at-death"),
            Map.entry("property-at-death", "/api/v1/estate/property-at-death"),
            Map.entry("payroll", "/api/v1/payroll"),
            Map.entry("oas-estimate", "/api/v1/personal/benefit/oas/estimate"),
            Map.entry("gis", "/api/v1/personal/benefit/oas/gis"),
            Map.entry("child-benefits", "/api/v1/personal/benefit/child"),
            Map.entry("sales-tax-credits", "/api/v1/personal/benefit/sales-tax-credits"),
            Map.entry("withdrawal-limits", "/api/v1/personal/registered/withdrawal-limits"),
            Map.entry("rrsp", "/api/v1/personal/registered/rrsp"),
            Map.entry("tfsa", "/api/v1/personal/registered/tfsa"),
            Map.entry("fhsa", "/api/v1/personal/registered/fhsa"),
            Map.entry("resp", "/api/v1/personal/registered/resp"),
            Map.entry("tosi", "/api/v1/personal/tosi"),
            Map.entry("corporate-attribution", "/api/v1/personal/corporate-attribution"));

    @Autowired
    MockMvc mvc;

    static Stream<String> scenarios() throws IOException {
        try (var dirs = Files.walk(SCENARIOS, 3)) {
            return dirs
                    .filter(p -> Files.exists(p.resolve("request.json")))
                    .filter(p -> !p.startsWith(ProjectionScenarios.ROOT) || Files.exists(p.resolve("response.json")))
                    .map(p -> SCENARIOS.relativize(p).toString())
                    .filter(p -> p.startsWith(ONLY))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    @Test
    void everyProjectionScenarioHasAValidLayout() throws IOException {
        try (var dirs = ProjectionScenarios.directories()) {
            for (var dir : dirs.sorted().toList()) {
                if (dir.getFileName().toString().startsWith("invalid-")) {
                    continue;
                }
                boolean hasResponse = Files.exists(dir.resolve("response.json"));
                boolean hasExpected = Files.exists(dir.resolve("expected.json"));
                boolean hasChecked = Files.exists(dir.resolve("checked.md"));
                assertThat(hasResponse && hasExpected)
                        .as("%s: cannot have both response.json and expected.json", dir)
                        .isFalse();
                if (hasExpected) {
                    assertThat(hasChecked)
                            .as("%s: expected.json requires a sibling checked.md", dir)
                            .isTrue();
                }
                if (hasChecked) {
                    assertThat(hasResponse || hasExpected)
                            .as("%s: checked.md requires response.json or expected.json", dir)
                            .isTrue();
                }
            }
        }
    }

    @Test
    void everyEndpointDirectoryIsMapped() throws IOException {
        try (var dirs = Files.list(SCENARIOS)) {
            assertThat(dirs.map(p -> p.getFileName().toString())).allMatch(ENDPOINTS::containsKey);
        }
    }

    /** Every scenario endpoint directory carries at least one {@code invalid-*} validation-refusal scenario. */
    @Test
    void everyEndpointDirectoryHasAnInvalidScenario() throws IOException {
        var missing = new java.util.ArrayList<String>();
        try (var dirs = Files.list(SCENARIOS)) {
            for (var dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                try (var walk = Files.walk(dir, 2)) {
                    boolean hasInvalid = walk.filter(Files::isDirectory)
                            .anyMatch(p -> p.getFileName().toString().startsWith("invalid-"));
                    if (!hasInvalid) {
                        missing.add(dir.getFileName().toString());
                    }
                }
            }
        }
        assertThat(missing)
                .as("scenario endpoint directories missing an invalid-* validation-refusal scenario")
                .isEmpty();
    }

    @ParameterizedTest(name = "{0}", allowZeroInvocations = true)
    @MethodSource("scenarios")
    void scenario(String scenario) throws Exception {
        var dir = SCENARIOS.resolve(scenario);
        var path = ENDPOINTS.get(SCENARIOS.relativize(dir).getName(0).toString());
        var endpoint = path;
        if (dir.getFileName().toString().startsWith("explained")) {
            endpoint += "?explain=true";
        }
        var request = Files.readString(dir.resolve("request.json"));
        var invalid = dir.getFileName().toString().startsWith("invalid-");
        assertThat(dir.resolve("response.json"))
                .as("%s: non-projection scenarios and wire contracts must have response.json", dir)
                .exists();

        var response = mvc.perform(
                        post(endpoint).contentType(MediaType.APPLICATION_JSON).content(request))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(invalid ? 400 : 200);
        var expected = Files.readString(dir.resolve("response.json"));
        var actual = response.getContentAsString(StandardCharsets.UTF_8);
        try {
            assertThatJson(actual)
                    .withTolerance(TOLERANCE)
                    .whenIgnoringPaths(IGNORED)
                    .when(paths(SETS), then(IGNORING_ARRAY_ORDER))
                    .isEqualTo(expected);
        } catch (AssertionError e) {
            if (!UPDATE) {
                throw e;
            }
            Files.writeString(
                    dir.resolve("response.json"),
                    ScenarioJson.updated(expected, actual, Set.of(IGNORED), Set.of(SETS), TOLERANCE));
        }
    }
}
