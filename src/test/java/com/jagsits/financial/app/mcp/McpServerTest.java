package com.jagsits.financial.app.mcp;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static net.javacrumbs.jsonunit.core.Option.IGNORING_ARRAY_ORDER;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jagsits.financial.app.CfoApplication;
import com.jagsits.financial.common.Json;
import io.modelcontextprotocol.json.schema.jackson3.DefaultJsonSchemaValidator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The MCP server at /mcp. One calculator scenario per tool (the first valid one, and the first invalid one where there
 * is one), its request called as the tool, answers what its endpoint does, an invalid one the 400's errors. One is
 * enough: this checks the plumbing (the tool, its schema and its error mapping), and the figures are
 * {@code ScenarioTest}'s, over every scenario.
 */
@SpringBootTest(
        classes = CfoApplication.class,
        properties = {"springdoc.api-docs.enabled=true", "spring.ai.mcp.server.enabled=true"})
@AutoConfigureMockMvc
@Tag("contract")
class McpServerTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios");
    private static final Path PROJECTIONS = SCENARIOS.resolve("projections");
    private static final String PROJECTIONS_ENDPOINT = "/api/v1/projections";
    private static final Path PROJECTION = PROJECTIONS.resolve("household/couple-survivor/request.json");
    private static final java.util.List<Path> REPRESENTATIVE_PROJECTIONS = java.util.List.of(
            PROJECTIONS.resolve("household/couple-survivor"),
            PROJECTIONS.resolve("corporations/explained-corporate-same-day"));
    private static final Map<String, String> ENDPOINTS = Map.ofEntries(
            Map.entry("personal-tax", "/api/v1/personal/tax"),
            Map.entry("cpp-estimate", "/api/v1/personal/benefit/cpp/estimate"),
            Map.entry("cpp-statement", "/api/v1/personal/benefit/cpp/statement"),
            Map.entry("oas-estimate", "/api/v1/personal/benefit/oas/estimate"),
            Map.entry("gis", "/api/v1/personal/benefit/oas/gis"),
            Map.entry("child-benefits", "/api/v1/personal/benefit/child"),
            Map.entry("sales-tax-credits", "/api/v1/personal/benefit/sales-tax-credits"),
            Map.entry("withdrawal-limits", "/api/v1/personal/registered/withdrawal-limits"),
            Map.entry("rrsp", "/api/v1/personal/registered/rrsp"),
            Map.entry("fhsa", "/api/v1/personal/registered/fhsa"),
            Map.entry("resp", "/api/v1/personal/registered/resp"),
            Map.entry("association", "/api/v1/corporate/association"),
            Map.entry("corporate-tax", "/api/v1/corporate/tax"),
            Map.entry("passive-income", "/api/v1/corporate/tax/passive-income"),
            Map.entry("hst", "/api/v1/hst"),
            Map.entry("payroll", "/api/v1/payroll"),
            Map.entry("capital-property", "/api/v1/capital-property"),
            Map.entry("probate", "/api/v1/estate/probate"),
            Map.entry("estate-income-tax", "/api/v1/estate/income-tax"),
            Map.entry("shares-at-death", "/api/v1/estate/shares-at-death"),
            Map.entry("property-at-death", "/api/v1/estate/property-at-death"),
            Map.entry("shareholder-debts", "/api/v1/personal/shareholder-debts"),
            Map.entry("spousal-attribution", "/api/v1/personal/spousal-attribution"),
            Map.entry("tfsa", "/api/v1/personal/registered/tfsa"),
            Map.entry("tosi", "/api/v1/personal/tosi"),
            Map.entry("corporate-attribution", "/api/v1/personal/corporate-attribution"),
            Map.entry("land-transfer-tax", "/api/v1/real-property/land-transfer-tax"),
            Map.entry("real-property", "/api/v1/real-property"),
            Map.entry("accounting-reconcile", "/api/v1/accounting/reconcile"),
            Map.entry("accounting-compliance", "/api/v1/accounting/compliance"),
            Map.entry("accounting-gifi", "/api/v1/accounting/gifi"),
            Map.entry("simulations-stress", "/api/v1/simulations/stress"));

    /** Each calculator's tool, its endpoint's operationId (docs/api.md, The OpenAPI spec), by its scenario folder. */
    private static final Map<String, String> TOOL_ENDPOINTS = ENDPOINTS.entrySet().stream()
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> operationId(e.getValue())));

    private static String operationId(String path) {
        return path.substring("/api/v1/".length()).replace('/', '-');
    }

    private static final TypeReference<Map<String, Object>> SCHEMA = new TypeReference<>() {};

    @Autowired
    MockMvc mvc;

    private final DefaultJsonSchemaValidator schemaValidator = new DefaultJsonSchemaValidator();
    private @org.jspecify.annotations.Nullable Map<String, Map<String, Object>> cachedInputSchemas;
    private @org.jspecify.annotations.Nullable Map<String, Map<String, Object>> cachedOutputSchemas;

    private Map<String, Map<String, Object>> inputSchemas() throws Exception {
        if (cachedInputSchemas == null) {
            loadSchemas();
        }
        return java.util.Objects.requireNonNull(cachedInputSchemas);
    }

    private Map<String, Map<String, Object>> outputSchemas() throws Exception {
        if (cachedOutputSchemas == null) {
            loadSchemas();
        }
        return java.util.Objects.requireNonNull(cachedOutputSchemas);
    }

    private void loadSchemas() throws Exception {
        var inputs = new java.util.HashMap<String, Map<String, Object>>();
        var outputs = new java.util.HashMap<String, Map<String, Object>>();
        rpc("tools/list", Map.of()).get("result").get("tools").forEach(t -> {
            var name = t.get("name").asString();
            inputs.put(name, Json.mapper().convertValue(t.get("inputSchema"), SCHEMA));
            outputs.put(name, Json.mapper().convertValue(t.get("outputSchema"), SCHEMA));
        });
        cachedInputSchemas = inputs;
        cachedOutputSchemas = outputs;
    }

    /**
     * Per tool, its first scenario in name order that its endpoint answers and its first invalid one (where it has
     * one), so the success and the 400 paths are each covered.
     */
    static Stream<String> scenarios() throws IOException {
        var byTool = new java.util.TreeMap<String, java.util.List<String>>();
        try (var dirs = Files.walk(SCENARIOS, 2)) {
            dirs.filter(p -> p.getNameCount() == SCENARIOS.getNameCount() + 2 && Files.isDirectory(p))
                    .filter(p -> TOOL_ENDPOINTS.containsKey(
                            p.getParent().getFileName().toString()))
                    .map(p -> SCENARIOS.relativize(p).toString())
                    .sorted()
                    .forEach(s -> byTool.computeIfAbsent(
                                    s.substring(0, s.indexOf('/')), _ -> new java.util.ArrayList<>())
                            .add(s));
        }
        var chosen = new java.util.ArrayList<String>();
        byTool.values().forEach(list -> {
            list.stream().filter(s -> !isInvalid(s)).findFirst().ifPresent(chosen::add);
            list.stream().filter(McpServerTest::isInvalid).findFirst().ifPresent(chosen::add);
        });
        return chosen.stream();
    }

    private static boolean isInvalid(String scenario) {
        return scenario.substring(scenario.indexOf('/') + 1).startsWith("invalid-");
    }

    /** Special tools tested by dedicated methods (with invocation, 400 error, and schema checks) rather than scenario folders. */
    private static final java.util.Set<String> SPECIAL_TOOLS = java.util.Set.of(
            "projections", "projections-compare", "optimizations", "personal-tax-marginal-rates", "calculator-years");

    @Test
    void everyLiveToolIsCoveredByTests() throws Exception {
        var liveTools = new java.util.TreeSet<String>();
        rpc("tools/list", Map.of())
                .get("result")
                .get("tools")
                .forEach(t -> liveTools.add(t.get("name").asString()));
        var expected = new java.util.TreeSet<String>(TOOL_ENDPOINTS.values());
        expected.addAll(SPECIAL_TOOLS);
        assertThat(liveTools)
                .as("every tool registered on the live MCP server must be covered by McpServerTest")
                .containsExactlyElementsOf(expected);
    }

    @Test
    void compareAnswersAsTheEndpointAndChecksErrorsAndSchemas() throws Exception {
        var baseline = withoutNulls(JsonMapper.shared().readTree(Files.readString(PROJECTION)));
        var comparison = (ObjectNode) baseline.deepCopy();
        ((ObjectNode) comparison.get("assumptions")).put("inflationRate", 0.03);
        var request = Map.of("baseline", baseline, "comparison", comparison);
        var inputValidation = schemaValidator.validate(
                java.util.Objects.requireNonNull(inputSchemas().get("projections-compare")),
                JsonMapper.shared().convertValue(request, Object.class));
        assertThat(inputValidation.valid()).as(inputValidation.errorMessage()).isTrue();

        var endpoint = mvc.perform(post("/api/v1/projections/compare")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonMapper.shared().writeValueAsString(request)))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        var result = rpc("tools/call", Map.of("name", "projections-compare", "arguments", request))
                .get("result");
        assertThat(result.has("isError") && result.get("isError").asBoolean()).isFalse();
        var text = result.get("content").get(0).get("text").asString();
        assertThatJson(text).whenIgnoringPaths("engine.version").isEqualTo(endpoint);

        var outputValidation = schemaValidator.validate(
                java.util.Objects.requireNonNull(outputSchemas().get("projections-compare")),
                JsonMapper.shared().readValue(text, Object.class));
        assertThat(outputValidation.valid()).as(outputValidation.errorMessage()).isTrue();

        for (var side : new String[] {"baseline", "comparison"}) {
            var invalidPlan = Map.of("people", java.util.List.of());
            var invalidCompare = side.equals("baseline")
                    ? Map.of("baseline", invalidPlan, "comparison", baseline)
                    : Map.of("baseline", baseline, "comparison", invalidPlan);
            var invalidEndpoint = mvc.perform(post("/api/v1/projections/compare")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(JsonMapper.shared().writeValueAsString(invalidCompare)))
                    .andReturn()
                    .getResponse();
            assertThat(invalidEndpoint.getStatus()).as(side).isEqualTo(400);
            var invalidResult = rpc("tools/call", Map.of("name", "projections-compare", "arguments", invalidCompare))
                    .get("result");
            assertThat(invalidResult.get("isError").asBoolean()).as(side).isTrue();
            var errorText = invalidResult.get("content").get(0).get("text").asString();
            assertThatJson(errorText)
                    .when(IGNORING_ARRAY_ORDER)
                    .node("errors")
                    .isEqualTo(Json.mapper()
                            .readTree(invalidEndpoint.getContentAsString(StandardCharsets.UTF_8))
                            .get("errors"));
            assertThat(Json.mapper()
                            .readTree(errorText)
                            .get("errors")
                            .valueStream()
                            .map(e -> e.get("field").asString()))
                    .as(side)
                    .isNotEmpty()
                    .allMatch(field -> field.startsWith(side + "."));
        }
    }

    @Test
    void theScenariosChosenCoverEveryTool() throws IOException {
        var covered =
                scenarios().map(s -> s.substring(0, s.indexOf('/'))).distinct().toList();
        assertThat(covered).containsExactlyInAnyOrderElementsOf(TOOL_ENDPOINTS.keySet());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void toolAnswersAsItsEndpoint(String scenario) throws Exception {
        var dir = SCENARIOS.resolve(scenario);
        var calculator = dir.getParent().getFileName().toString();
        var request = withoutNulls(JsonMapper.shared().readTree(Files.readString(dir.resolve("request.json"))));
        var endpoint = mvc.perform(post(ENDPOINTS.get(calculator))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonMapper.shared().writeValueAsString(request)))
                .andReturn()
                .getResponse();

        var result = rpc("tools/call", Map.of("name", TOOL_ENDPOINTS.get(calculator), "arguments", request))
                .get("result");

        var text = result.get("content").get(0).get("text").asString();
        if (endpoint.getStatus() == 400) {
            assertThat(result.get("isError").asBoolean()).isTrue();
            assertThatJson(text)
                    .when(IGNORING_ARRAY_ORDER)
                    .node("errors")
                    .isEqualTo(Json.mapper()
                            .readTree(endpoint.getContentAsString(StandardCharsets.UTF_8))
                            .get("errors"));
        } else {
            assertThat(result.has("isError") && result.get("isError").asBoolean())
                    .isFalse();
            assertThatJson(text)
                    .whenIgnoringPaths("engine.version")
                    .isEqualTo(endpoint.getContentAsString(StandardCharsets.UTF_8));
        }
    }

    /**
     * What a model reads of a tool's input is what its endpoint takes: every request the endpoint answers conforms to
     * the schema (each field there, as its type, none it doesn't require marked required).
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void schemaTakesWhatTheEndpointAnswers(String scenario) throws Exception {
        var dir = SCENARIOS.resolve(scenario);
        if (dir.getFileName().toString().startsWith("invalid-")) {
            return;
        }
        var tool = TOOL_ENDPOINTS.get(dir.getParent().getFileName().toString());
        var schema = java.util.Objects.requireNonNull(inputSchemas().get(tool), tool);
        var request = JsonMapper.shared().readValue(Files.readString(dir.resolve("request.json")), Object.class);

        var validation = schemaValidator.validate(schema, withoutNulls(request));

        assertThat(validation.valid()).as(validation.errorMessage()).isTrue();
    }

    /**
     * What a model reads of a tool's answer is what its endpoint gives: every scenario with a recorded response.json
     * (every calculator's, each search's, each stress scenario's) plus representative live projections (plain and
     * explained) conforms to the tool's output schema. Every projection scenario's response is also validated against
     * the {@code projections} output schema in {@code ProjectionScenarioChecksTest} on its shared run.
     */
    @Test
    void outputSchemaTakesWhatTheEndpointsAnswer() throws Exception {
        var schemas = outputSchemas();
        var checked = new java.util.TreeMap<String, Integer>();
        var failed = new java.util.ArrayList<String>();
        try (var dirs = Files.walk(SCENARIOS)) {
            for (var dir : dirs.filter(p -> Files.exists(p.resolve("request.json")))
                    .sorted()
                    .toList()) {
                // The plan's tools' folders are named as their operations are.
                var folder = SCENARIOS.relativize(dir).getName(0).toString();
                var tool = TOOL_ENDPOINTS.getOrDefault(folder, folder);
                if (!schemas.containsKey(tool) || dir.getFileName().toString().startsWith("invalid-")) {
                    continue;
                }
                if (dir.startsWith(PROJECTIONS)
                        && !Files.exists(dir.resolve("response.json"))
                        && !REPRESENTATIVE_PROJECTIONS.contains(dir)) {
                    continue;
                }
                var answer = JsonMapper.shared().readValue(answered(dir), Object.class);

                var validation = schemaValidator.validate(schemas.get(tool), answer);

                if (!validation.valid()) {
                    failed.add(dir + ": " + validation.errorMessage());
                }
                checked.merge(tool, 1, Integer::sum);
            }
        }
        assertThat(failed).isEmpty();
        assertThat(checked.keySet()).containsAll(TOOL_ENDPOINTS.values()).contains("projections", "optimizations");
    }

    /**
     * What the endpoint answers a scenario: its recorded response.json, or, for a projection's input-only plan fixture
     * (docs/testing.md, Scenarios), which records none, what the endpoint answers its request now.
     */
    private String answered(Path dir) throws Exception {
        var recorded = dir.resolve("response.json");
        if (Files.exists(recorded)) {
            return Files.readString(recorded);
        }
        assertThat(dir.startsWith(PROJECTIONS))
                .as("%s: only a projection's plan fixture goes without a response.json", dir)
                .isTrue();
        var explain = dir.getFileName().toString().startsWith("explained");
        var response = mvc.perform(post(explain ? PROJECTIONS_ENDPOINT + "?explain=true" : PROJECTIONS_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(Files.readString(dir.resolve("request.json"))))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).as(dir.toString()).isEqualTo(200);
        return response.getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void everyCalculatorIsATool() throws Exception {
        try (var dirs = Files.list(SCENARIOS)) {
            var calculators = dirs.map(p -> p.getFileName().toString())
                    .filter(ENDPOINTS::containsKey)
                    .toList();
            assertThat(calculators).containsExactlyInAnyOrderElementsOf(TOOL_ENDPOINTS.keySet());
        }
    }

    /** Every tool, resource and result-amounts resource the server exposes is well-formed and free of OpenAPI-only keys. */
    @Test
    void serverAsAModelSeesIt() throws Exception {
        var tools = rpc("tools/list", Map.of()).get("result").get("tools");
        var toolNames = new java.util.ArrayList<String>();
        for (var tool : tools) {
            var name = tool.get("name").asString();
            toolNames.add(name);
            assertThat(tool.path("title").asString("")).as(name).isNotBlank();
            assertThat(tool.path("description").asString("")).as(name).isNotBlank();
            assertCleanJsonSchema(name + ".inputSchema", tool.get("inputSchema"));
            assertCleanJsonSchema(name + ".outputSchema", tool.get("outputSchema"));
        }
        assertThat(toolNames)
                .doesNotHaveDuplicates()
                .containsAll(TOOL_ENDPOINTS.values())
                .contains("projections", "optimizations", "simulations-stress");

        var resources = rpc("resources/list", Map.of()).get("result").get("resources");
        assertThat(resources).isNotEmpty();
        assertThat(rpc("resources/templates/list", Map.of()).get("result").get("resourceTemplates"))
                .isNotEmpty();
        var resultsResources = new java.util.ArrayList<String>();
        for (var resource : resources) {
            var uri = resource.get("uri").asString();
            if (uri.startsWith("cfo://results/")) {
                var text = rpc("resources/read", Map.of("uri", uri))
                        .get("result")
                        .get("contents")
                        .get(0)
                        .get("text")
                        .asString();
                assertThat(text).as(uri).isNotBlank();
                resultsResources.add(uri.substring(uri.lastIndexOf('/') + 1));
            }
        }
        assertThat(resultsResources).containsAll(TOOL_ENDPOINTS.values()).contains("projections", "optimizations");
    }

    private void assertCleanJsonSchema(String label, JsonNode schema) {
        assertThat(schema).as(label).isNotNull();
        assertThat(schema.path("type").asString("").equals("object") || schema.has("oneOf"))
                .as(label)
                .isTrue();
        if (schema.has("$schema")) {
            assertThat(schema.get("$schema").asString())
                    .as(label)
                    .isEqualTo("https://json-schema.org/draft/2020-12/schema");
        }
        assertNoOpenApiOnlyKeywords(label, schema);
    }

    private void assertNoOpenApiOnlyKeywords(String label, JsonNode node) {
        if (node.isObject()) {
            for (var key : node.propertyNames()) {
                assertThat(key).as(label).isNotIn("readOnly", "writeOnly", "discriminator", "x-sources");
                assertNoOpenApiOnlyKeywords(label + "." + key, node.get(key));
            }
        } else if (node.isArray()) {
            for (var item : node) {
                assertNoOpenApiOnlyKeywords(label, item);
            }
        }
    }

    /** The plan's summary and warnings, as the endpoint gives them with no years, then with the years asked for. */
    @Test
    void projectAnswersAsTheEndpoint() throws Exception {
        var plan = withoutNulls(JsonMapper.shared().readTree(Files.readString(PROJECTION)));
        for (var years : new String[] {"none", "2027"}) {
            var endpoint = mvc.perform(post("/api/v1/projections?years=" + years)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(JsonMapper.shared().writeValueAsString(plan)))
                    .andReturn()
                    .getResponse()
                    .getContentAsString(StandardCharsets.UTF_8);
            var arguments = years.equals("none") ? Map.of("plan", plan) : Map.of("plan", plan, "years", years);
            var inputValidation = schemaValidator.validate(
                    java.util.Objects.requireNonNull(inputSchemas().get("projections")),
                    JsonMapper.shared().convertValue(arguments, Object.class));
            assertThat(inputValidation.valid())
                    .as(inputValidation.errorMessage())
                    .isTrue();
            var text = rpc("tools/call", Map.of("name", "projections", "arguments", arguments))
                    .get("result")
                    .get("content")
                    .get(0)
                    .get("text")
                    .asString();

            assertThatJson(text).whenIgnoringPaths("engine.version").isEqualTo(endpoint);
        }
    }

    @Test
    void marginalRatesAnswerAsTheEndpoint() throws Exception {
        var endpoint = mvc.perform(get("/api/v1/personal/tax/marginal-rates?year=2026&age=67"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        var args = Map.<String, Object>of("year", 2026, "age", 67);
        var inputValidation = schemaValidator.validate(
                java.util.Objects.requireNonNull(inputSchemas().get("personal-tax-marginal-rates")), args);
        assertThat(inputValidation.valid()).as(inputValidation.errorMessage()).isTrue();
        var text = rpc("tools/call", Map.of("name", "personal-tax-marginal-rates", "arguments", args))
                .get("result")
                .get("content")
                .get(0)
                .get("text")
                .asString();

        assertThatJson(text).whenIgnoringPaths("engine.version").isEqualTo(endpoint);
        var outputValidation = schemaValidator.validate(
                java.util.Objects.requireNonNull(outputSchemas().get("personal-tax-marginal-rates")),
                JsonMapper.shared().readValue(text, Object.class));
        assertThat(outputValidation.valid()).as(outputValidation.errorMessage()).isTrue();

        var invalidEndpoint = mvc.perform(get("/api/v1/personal/tax/marginal-rates?year=1900&age=67"))
                .andReturn()
                .getResponse();
        assertThat(invalidEndpoint.getStatus()).isEqualTo(400);
        var invalidResult = rpc(
                        "tools/call",
                        Map.of("name", "personal-tax-marginal-rates", "arguments", Map.of("year", 1900, "age", 67)))
                .get("result");
        assertThat(invalidResult.get("isError").asBoolean()).isTrue();
        assertThatJson(invalidResult.get("content").get(0).get("text").asString())
                .when(IGNORING_ARRAY_ORDER)
                .node("errors")
                .isEqualTo(Json.mapper()
                        .readTree(invalidEndpoint.getContentAsString(StandardCharsets.UTF_8))
                        .get("errors"));
    }

    /** The endpoint's answer with the best few of the other plans tried, and a plan's errors as the endpoint's. */
    @Test
    void optimizeAnswersAsTheEndpointWithItsBestRunnersUp() throws Exception {
        var manyRunnersUp = (ObjectNode) withoutNulls(JsonMapper.shared()
                .readTree(Files.readString(SCENARIOS.resolve("optimizations/wire-contract/request.json"))));
        manyRunnersUp.set("variables", JsonMapper.shared().readTree("""
                        [{"_type":"RETIREMENT_DATE","personId":"p1","dates":[
                          "2026-01-01","2026-04-01","2026-07-01","2026-10-01",
                          "2027-01-01","2027-04-01","2027-07-01"
                        ]}]"""));
        var invalidPlan = withoutNulls(JsonMapper.shared()
                .readTree(Files.readString(SCENARIOS.resolve("optimizations/invalid-plan/request.json"))));
        for (var entry : Map.of("many-runners-up", manyRunnersUp, "invalid-plan", invalidPlan)
                .entrySet()) {
            var scenario = entry.getKey();
            var request = entry.getValue();
            var endpoint = Json.mapper()
                    .readTree(mvc.perform(post("/api/v1/optimizations")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(JsonMapper.shared().writeValueAsString(request)))
                            .andReturn()
                            .getResponse()
                            .getContentAsString(StandardCharsets.UTF_8));

            var result = rpc("tools/call", Map.of("name", "optimizations", "arguments", request))
                    .get("result");
            if (!scenario.equals("invalid-plan")) {
                var inputValidation = schemaValidator.validate(
                        java.util.Objects.requireNonNull(inputSchemas().get("optimizations")),
                        JsonMapper.shared().convertValue(request, Object.class));
                assertThat(inputValidation.valid())
                        .as(inputValidation.errorMessage())
                        .isTrue();
            }

            var answer = Json.mapper()
                    .readTree(result.get("content").get(0).get("text").asString());
            if (endpoint.has("errors")) {
                assertThat(result.get("isError").asBoolean()).isTrue();
                assertThatJson(answer.get("errors")).when(IGNORING_ARRAY_ORDER).isEqualTo(endpoint.get("errors"));
                continue;
            }
            var runnersUp = (ArrayNode) endpoint.get("runnersUp");
            assertThat(runnersUp.size()).as(scenario).isGreaterThan(5);
            while (runnersUp.size() > 5) {
                runnersUp.remove(runnersUp.size() - 1);
            }
            assertThatJson(answer).whenIgnoringPaths("engine.version").isEqualTo(endpoint);
        }
    }

    @Test
    void referenceListsAsTheirEndpoints() throws Exception {
        var lists = Map.of(
                "plan-provinces", "/api/v1/projections/provinces",
                "stress-presets", "/api/v1/simulations/stress/presets",
                "locked-in-jurisdictions", "/api/v1/personal/registered/withdrawal-limits/jurisdictions");
        for (var list : lists.entrySet()) {
            var endpoint = mvc.perform(get(list.getValue()))
                    .andReturn()
                    .getResponse()
                    .getContentAsString(StandardCharsets.UTF_8);

            var text = rpc("resources/read", Map.of("uri", "cfo://reference/" + list.getKey()))
                    .get("result")
                    .get("contents")
                    .get(0)
                    .get("text")
                    .asString();

            assertThatJson(text).as(list.getKey()).isEqualTo(endpoint);
        }
    }

    @Test
    void projectNamesThePlansErrorsUnderIt() throws Exception {
        var invalidPlan = Map.of("people", java.util.List.of());
        var endpoint = mvc.perform(post("/api/v1/projections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonMapper.shared().writeValueAsString(invalidPlan)))
                .andReturn()
                .getResponse();
        assertThat(endpoint.getStatus()).isEqualTo(400);
        var result = rpc("tools/call", Map.of("name", "projections", "arguments", Map.of("plan", invalidPlan)))
                .get("result");

        assertThat(result.get("isError").asBoolean()).isTrue();
        var errors = Json.mapper()
                .readTree(result.get("content").get(0).get("text").asString())
                .get("errors");
        assertThat(errors.valueStream().map(e -> e.get("field").asString()))
                .isNotEmpty()
                .allMatch(field -> field.startsWith("plan."));
        var expected = Json.mapper()
                .readTree(endpoint.getContentAsString(StandardCharsets.UTF_8))
                .get("errors")
                .valueStream()
                .map(e -> Map.of(
                        "field",
                        "plan." + e.get("field").asString(),
                        "message",
                        e.get("message").asString()))
                .toList();
        assertThatJson(errors).when(IGNORING_ARRAY_ORDER).isEqualTo(expected);
    }

    @Test
    void yearsOfATool() throws Exception {
        var args = Map.<String, Object>of("tool", "personal-tax");
        var inputValidation = schemaValidator.validate(
                java.util.Objects.requireNonNull(inputSchemas().get("calculator-years")), args);
        assertThat(inputValidation.valid()).as(inputValidation.errorMessage()).isTrue();
        var result = rpc("tools/call", Map.of("name", "calculator-years", "arguments", args))
                .get("result");
        var years = mvc.perform(get("/api/v1/personal/tax/years"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThatJson(result.get("content").get(0).get("text").asString()).isEqualTo(years);
        var outputValidation = schemaValidator.validate(
                java.util.Objects.requireNonNull(outputSchemas().get("calculator-years")),
                JsonMapper.shared()
                        .readValue(result.get("content").get(0).get("text").asString(), Object.class));
        assertThat(outputValidation.valid()).as(outputValidation.errorMessage()).isTrue();
    }

    @Test
    void unknownToolInYears() throws Exception {
        var result = rpc("tools/call", Map.of("name", "calculator-years", "arguments", Map.of("tool", "nothing")))
                .get("result");

        assertThat(result.get("isError").asBoolean()).isTrue();
        assertThatJson(result.get("content").get(0).get("text").asString())
                .isEqualTo("{\"errors\":[{\"field\":\"tool\",\"message\":\"is not a recognized value\"}]}");
    }

    @Test
    void everyToolsGuideSectionIsAResource() throws Exception {
        var resources = rpc("resources/list", Map.of()).get("result").get("resources");
        var tools = rpc("tools/list", Map.of()).get("result").get("tools");
        for (JsonNode tool : tools) {
            var description = tool.get("description").asString();
            var help = description.replaceAll("(?s).*What each input means: the resource (\\S+?); .*", "$1");
            if (help.equals(description)) {
                continue;
            }
            var uri = help;
            assertThat(resources.valueStream().map(r -> r.get("uri").asString()))
                    .as(tool.get("name").asString())
                    .contains(uri);
            var markdown = rpc("resources/read", Map.of("uri", uri))
                    .get("result")
                    .get("contents")
                    .get(0)
                    .get("text")
                    .asString();
            assertThat(markdown).as(help).startsWith("# ");
        }
    }

    @Test
    void aGuideSectionReadsAtAYear() throws Exception {
        var latest = read("guide://planning/accounts");

        assertThat(read("guide://planning/accounts?year=2027")).isEqualTo(latest);
        assertThat(read("guide://planning/accounts?year=2025"))
                .isNotEqualTo(latest)
                .startsWith("# ");
        assertThat(rpc("resources/read", Map.of("uri", "guide://planning/accounts?year=1999"))
                        .get("error")
                        .toString())
                .contains("or later");
    }

    private String read(String uri) throws Exception {
        return rpc("resources/read", Map.of("uri", uri))
                .get("result")
                .get("contents")
                .get(0)
                .get("text")
                .asString();
    }

    /**
     * The SDK reads a call's arguments through its mapper, which leaves out nulls: a field a model sends as null is
     * one it left out.
     */
    @SuppressWarnings("unchecked")
    private static Object withoutNulls(Object value) {
        if (value instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).values().removeIf(java.util.Objects::isNull);
            map.values().forEach(McpServerTest::withoutNulls);
        } else if (value instanceof java.util.List<?> list) {
            list.forEach(McpServerTest::withoutNulls);
        }
        return value;
    }

    private static JsonNode withoutNulls(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.properties().removeIf(e -> e.getValue().isNull());
            object.forEach(McpServerTest::withoutNulls);
        } else if (node instanceof ArrayNode array) {
            array.forEach(McpServerTest::withoutNulls);
        }
        return node;
    }

    private JsonNode rpc(String method, Map<String, Object> params) throws Exception {
        // Written plainly: the API's mapper would leave out what's empty in a request.
        var body = JsonMapper.shared()
                .writeValueAsString(Map.of("jsonrpc", "2.0", "id", 1, "method", method, "params", params));
        var response = mvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                        .content(body))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        return Json.mapper().readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }
}
