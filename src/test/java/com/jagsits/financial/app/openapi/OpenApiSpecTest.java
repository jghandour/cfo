package com.jagsits.financial.app.openapi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jagsits.financial.app.CfoApplication;
import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.app.guide.GuideSection;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The API as an OpenAPI spec: checks what springdoc serves at /v3/api-docs (docs/api.md, The OpenAPI spec), and keeps
 * the command line's table of its operations in src/main/resources/api/commands.tsv ({@code -Dopenapi.update=true}
 * rewrites it).
 */
@SpringBootTest(classes = CfoApplication.class, properties = "springdoc.api-docs.enabled=true")
@AutoConfigureMockMvc
@Tag("contract")
class OpenApiSpecTest implements WithAssertions {

    private static final Path COMMANDS = Path.of("src/main/resources/api/commands.tsv");
    private static final Path FRONTEND_SCHEMA = Path.of("frontend/src/api/schema.d.ts");
    private static final Path FRONTEND_SRC = Path.of("frontend/src");
    private static final Path OPENAPI_JSON = Path.of("target/openapi.json");
    private static final Pattern SCHEMA_REF =
            Pattern.compile("components\\[\"schemas\"\\]\\[\"([^\"]+)\"\\]|components\\['schemas'\\]\\['([^']+)'\\]");
    private static final Pattern SCHEMA_PATH_KEY =
            Pattern.compile("^\\s{4}\"(/api/v1/[^\"]+)\": \\{", Pattern.MULTILINE);
    private static final boolean UPDATE = Boolean.getBoolean("openapi.update");

    private @Nullable JsonNode liveSpec;

    @Autowired
    MockMvc mvc;

    @Autowired
    SchemaNames names;

    @Autowired
    Guide guide;

    @Test
    void noTwoTypesShareASchemaName() throws Exception {
        mvc.perform(get("/v3/api-docs")).andReturn();
        assertThat(names.collisions()).isEmpty();
    }

    @Test
    void monthDayFieldsAreStringsWithPattern() throws Exception {
        var schemas = spec().get("components").get("schemas");
        var taxYearEnd = schemas.get("Corporation").get("properties").get("taxYearEnd");
        assertThat(taxYearEnd.get("type").asString()).isEqualTo("string");
        assertThat(taxYearEnd.get("pattern").asString()).contains("--");
    }

    @Test
    void everyKindSaysItsOwnType() throws Exception {
        var schemas = spec().get("components").get("schemas");
        var bases = 0;
        for (var schema : schemas.values()) {
            assertThat(schema.has("allOf"))
                    .as("no schema is an allOf back to a base")
                    .isFalse();
            if (schema.has("oneOf")) {
                bases++;
                assertThat(schema.get("discriminator").get("propertyName").asString())
                        .isEqualTo("_type");
                var mapping = schema.get("discriminator").get("mapping");
                assertThat(mapping.size()).isEqualTo(schema.get("oneOf").size());
                for (var id : mapping.propertyNames()) {
                    var ref = mapping.get(id).asString();
                    var kind = schemas.get(ref.substring("#/components/schemas/".length()));
                    assertThat(kind.get("properties").get("_type").get("const").asString())
                            .as(ref)
                            .isEqualTo(id);
                    assertThat(kind.get("required").valueStream().map(JsonNode::asString))
                            .as(ref)
                            .contains("_type");
                }
            }
        }
        assertThat(bases).isGreaterThan(40);
    }

    /** docs/api.md, The OpenAPI spec: the path after the prefix, its variables left out, a shared one by method. */
    @Test
    void eachOperationIsNamedByItsPath() throws Exception {
        var ids = new ArrayList<String>();
        for (var operation : operations()) {
            var id = operation.node().get("operationId").asString();
            var name = operation
                    .path()
                    .substring("/api/v1/".length())
                    .replaceAll("/\\{[^}]+}", "")
                    .replace('/', '-');
            assertThat(id).as(operation.as()).isIn(name, name + "-" + operation.method(), name + "-list");
            assertThat(id).as(operation.as()).matches("[a-z0-9]+(-[a-z0-9]+)*");
            ids.add(id);
        }
        assertThat(ids).doesNotHaveDuplicates().hasSizeGreaterThan(60);
    }

    /** docs/api.md, The OpenAPI spec: a few words, sentence case, no full stop; and what it answers. */
    @Test
    void eachOperationIsSummarizedAndDescribed() throws Exception {
        for (var operation : operations()) {
            var summary = operation.node().path("summary").asString("");
            assertThat(summary).as(operation.as()).isNotBlank().doesNotEndWith(".");
            assertThat(summary).as(operation.as()).doesNotContain("\t", "\n");
            assertThat(operation.node().path("description").asString(""))
                    .as(operation.as())
                    .isNotBlank();
        }
    }

    @Test
    void eachOperationHasItsAreasTagAndAnswersJson() throws Exception {
        var tags = new HashSet<String>();
        spec().get("tags").forEach(tag -> {
            assertThat(tag.get("description").asString()).isNotBlank();
            tags.add(tag.get("name").asString());
        });
        for (var operation : operations()) {
            assertThat(operation.node().get("tags").valueStream().map(JsonNode::asString))
                    .as(operation.as())
                    .singleElement()
                    .isIn(tags);
            for (var response : operation.node().get("responses").values()) {
                if (response.has("content")) {
                    assertThat(response.get("content").propertyNames())
                            .as(operation.as())
                            .isSubsetOf(
                                    "application/json",
                                    "application/problem+json",
                                    "text/markdown;charset=UTF-8",
                                    "text/html",
                                    "text/plain");
                }
            }
        }
    }

    @Test
    void anOperationThatReadsARequestDeclaresItsBadRequest() throws Exception {
        for (var operation : operations()) {
            var node = operation.node();
            var readsQuery = node.has("parameters")
                    && node.get("parameters")
                            .valueStream()
                            .anyMatch(p -> p.get("in").asString().equals("query"));
            assertThat(node.get("responses").has("400"))
                    .as(operation.as())
                    .isEqualTo(node.has("requestBody") || readsQuery);
        }
    }

    /** What the spec says a 400 is, the API answers. */
    @Test
    void aBadRequestIsTheProblemTheSpecDeclares() throws Exception {
        var response = mvc.perform(post("/api/v1/personal/tax")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"year\": \"x\"}"))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        var problem = JsonMapper.shared().readTree(response.getContentAsString());
        var declared = spec().get("components").get("schemas").get("Problem");
        assertThat(problem.propertyNames())
                .containsAll(declared.get("required")
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList());
        assertThat(declared.get("properties").propertyNames()).containsAll(problem.propertyNames());
        assertThat(problem.get("errors").get(0).propertyNames()).containsExactlyInAnyOrder("field", "message");
    }

    /**
     * Each operation's id, method, path and summary, a tab between, in the ids' order: what bin/cfo reads (docs/architecture.md, app).
     */
    @Test
    void theCommandsAreTheSpecsOperations() throws Exception {
        var live = spec();
        var lines = new java.util.TreeMap<String, String>();
        var paths = live.get("paths");
        for (var path : paths.propertyNames()) {
            for (var method : paths.get(path).propertyNames()) {
                var operation = paths.get(path).get(method);
                var id = operation.get("operationId").asString();
                lines.put(
                        id,
                        String.join(
                                "\t",
                                id,
                                method.toUpperCase(java.util.Locale.ROOT),
                                path,
                                operation.get("summary").asString()));
            }
        }
        var table = String.join("\n", lines.values()) + "\n";
        if (UPDATE) {
            Files.writeString(COMMANDS, table);
            return;
        }
        assertThat(table).isEqualTo(Files.readString(COMMANDS));
    }

    /**
     * {@code frontend/src/api/schema.d.ts} stays in sync with the live OpenAPI spec: the set of paths matches exactly,
     * every operationId is present, and every {@code components["schemas"]["..."]} reference in {@code schema.d.ts} and
     * frontend source files resolves to a schema in the spec. (Field-level DTO changes still require regenerating
     * {@code schema.d.ts} via {@code npm --prefix frontend run api:types}.)
     */
    @Test
    void frontendSchemaMatchesTheOpenApiSpec() throws Exception {
        var live = spec();
        var schemaTs = Files.readString(FRONTEND_SCHEMA);
        var livePaths = new TreeSet<String>();
        var missingOperations = new ArrayList<String>();
        var paths = live.get("paths");
        for (var path : paths.propertyNames()) {
            livePaths.add(path);
            for (var method : paths.get(path).propertyNames()) {
                var id = paths.get(path).get(method).get("operationId").asString();
                if (!schemaTs.contains("operations[\"" + id + "\"]")) {
                    missingOperations.add(id);
                }
            }
        }
        var schemaPaths = new TreeSet<String>();
        var pathMatcher = SCHEMA_PATH_KEY.matcher(schemaTs);
        while (pathMatcher.find()) {
            schemaPaths.add(pathMatcher.group(1));
        }
        var schemas = live.get("components").get("schemas");
        var unknownRefs = new TreeSet<String>();
        try (var walk = Files.walk(FRONTEND_SRC)) {
            for (var file : walk.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".ts") || p.toString().endsWith(".vue"))
                    .toList()) {
                var matcher = SCHEMA_REF.matcher(Files.readString(file));
                while (matcher.find()) {
                    var name = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
                    if (!schemas.has(name)) {
                        unknownRefs.add(FRONTEND_SRC.relativize(file) + ": " + name);
                    }
                }
            }
        }
        assertThat(schemaPaths)
                .as("OpenAPI paths in " + FRONTEND_SCHEMA + " (run npm --prefix frontend run api:types)")
                .containsExactlyInAnyOrderElementsOf(livePaths);
        assertThat(missingOperations)
                .as("OpenAPI operationIds missing from " + FRONTEND_SCHEMA)
                .isEmpty();
        assertThat(unknownRefs)
                .as("Unknown components['schemas'][...] references in frontend/src")
                .isEmpty();
    }

    /** docs/api.md, The OpenAPI spec: an amount is in whole cents, a rate and a factor have formats of their own. */
    @Test
    void anAmountIsInWholeCentsAndARateAndAFactorHaveTheirFormats() throws Exception {
        var seen = new java.util.EnumMap<Kind, Integer>(Kind.class);
        eachProperty((owner, field, property) -> {
            var kind = Kind.of(valueClass(field.getGenericType()));
            if (kind == null || property.has("$ref")) {
                return;
            }
            var leaf = leaf(property);
            seen.merge(kind, 1, Integer::sum);
            var as = owner + "." + field.getName();
            assertThat(leaf.path("format").asString()).as(as).isEqualTo(kind.format);
            assertThat(leaf.has("multipleOf")).as(as).isEqualTo(kind == Kind.MONEY);
            if (kind == Kind.MONEY) {
                assertThat(leaf.get("multipleOf").decimalValue()).as(as).isEqualByComparingTo("0.01");
            }
        });
        assertThat(seen.keySet()).containsExactlyInAnyOrder(Kind.values());
        assertThat(seen.get(Kind.MONEY)).isGreaterThan(1000);
    }

    @Test
    void aMapKeyedByYearNamesItsKeysByTheirDigits() throws Exception {
        var seen = new int[1];
        eachProperty((owner, field, property) -> {
            if (field.getGenericType() instanceof ParameterizedType map
                    && map.getRawType() == Map.class
                    && map.getActualTypeArguments()[0] == Year.class) {
                seen[0]++;
                assertThat(property.get("propertyNames").get("pattern").asString())
                        .as(owner + "." + field.getName())
                        .isEqualTo("^[0-9]{4}$");
            }
        });
        assertThat(seen[0]).isGreaterThan(0);
    }

    /** What the id names, from its type: the validators that check it are on the request as a whole. */
    @Test
    void anIdOfAnotherPartOfTheRequestSaysWhatItNames() throws Exception {
        var seen = new int[1];
        eachProperty((owner, field, property) -> {
            var named = switch (valueClass(field.getGenericType()).getSimpleName()) {
                case "PersonId" -> "a person";
                case "CorporationId" -> "a corporation";
                case "AccountId" -> "an account";
                default -> null;
            };
            if (named == null || field.getName().equals("id") || property.has("x-sources")) {
                return;
            }
            seen[0]++;
            assertThat(property.path("description").asString())
                    .as(owner + "." + field.getName())
                    .isEqualTo("The id of " + named + " in the request");
        });
        assertThat(seen[0]).isGreaterThan(10);
    }

    /** The guide's {@code ## Fields} lists key their texts by a schema's name and its property (docs/api.md). */
    @Test
    void everyFieldsKeyNamesAPropertyOfTheSpec() throws Exception {
        var schemas = live().get("components").get("schemas");
        var unknown = guide.fields().keySet().stream()
                .filter(key -> !schemas.path(key.substring(0, Math.max(key.lastIndexOf('.'), 0)))
                        .path("properties")
                        .has(key.substring(key.lastIndexOf('.') + 1)))
                .toList();
        assertThat(unknown).as("Fields keys that are no property of the spec").isEmpty();
    }

    /**
     * Every property a request can carry that holds a value says what it is (docs/api.md, The OpenAPI spec): its form
     * line, its statute, the planner's mark or the guide's {@code ## Fields} list. A kind's {@code _type}, an {@code id}
     * or {@code name} and a container (an object, or a list or map of them) hold none. The ones missing are written to
     * target/fields-missing.txt, by the area of the guide section documenting the operation they are reached from and
     * within it by kind.
     */
    @Test
    void everyRequestPropertyThatHoldsAValueHasADescription() throws Exception {
        var spec = live();
        var schemas = spec.get("components").get("schemas");
        var byArea = new TreeMap<String, Map<PropertyKind, Set<String>>>();
        var all = new HashSet<String>();
        var paths = spec.get("paths");
        for (var path : paths.propertyNames()) {
            for (var method : paths.get(path).propertyNames()) {
                var operation = paths.get(path).get(method);
                var area = guide.documenting(operation.get("operationId").asString())
                        .map(GuideSection::area)
                        .orElse("(no section)");
                var reached = new LinkedHashSet<String>();
                operation
                        .path("requestBody")
                        .path("content")
                        .values()
                        .forEach(c -> reach(c.get("schema"), schemas, reached));
                operation.path("parameters").forEach(p -> reach(p.get("schema"), schemas, reached));
                for (var name : reached) {
                    var properties = schemas.get(name).path("properties");
                    for (var property : properties.propertyNames()) {
                        var schema = properties.get(property);
                        var kind = PropertyKind.of(property, schema, schemas);
                        if (kind != null
                                && !schema.path("readOnly").asBoolean(false)
                                && schema.path("description").asString("").isBlank()) {
                            byArea.computeIfAbsent(area, _ -> new TreeMap<>())
                                    .computeIfAbsent(kind, _ -> new java.util.TreeSet<>())
                                    .add(name + "." + property);
                            all.add(name + "." + property);
                        }
                    }
                }
            }
        }
        var report = new StringBuilder();
        var counts = new StringBuilder();
        byArea.forEach((area, kinds) -> {
            report.append(area)
                    .append(" (")
                    .append(kinds.values().stream().mapToInt(Set::size).sum())
                    .append(")\n");
            counts.append(area).append(" [");
            kinds.forEach((kind, missing) -> {
                report.append("  ")
                        .append(kind.label)
                        .append(" (")
                        .append(missing.size())
                        .append(")\n");
                missing.forEach(key -> report.append("    ").append(key).append('\n'));
                counts.append(kind.label).append(' ').append(missing.size()).append(", ");
            });
            counts.append("] ");
        });
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/fields-missing.txt"), report.toString());
        assertThat(all)
                .as("request properties that hold a value and have no description, by area and kind: " + counts
                        + "in all " + all.size() + " (the list is target/fields-missing.txt)")
                .isEmpty();
    }

    /**
     * Every request property that is an amount, a rate or a factor (or a list or map of them) says what it is: an
     * {@code x-sources}, from its annotations (a form's line, a statute, {@code @Given} for a figure the request gives
     * that no form or statute defines). The guide's {@code ## Fields} line alone doesn't (docs/api.md). Written to
     * target/amounts-unclassified.txt, by schema.
     */
    @Test
    void everyRequestAmountSaysWhatItIs() throws Exception {
        var spec = live();
        var schemas = spec.get("components").get("schemas");
        var reached = new LinkedHashSet<String>();
        var paths = spec.get("paths");
        for (var path : paths.propertyNames()) {
            for (var method : paths.get(path).propertyNames()) {
                var operation = paths.get(path).get(method);
                operation
                        .path("requestBody")
                        .path("content")
                        .values()
                        .forEach(c -> reach(c.get("schema"), schemas, reached));
                operation.path("parameters").forEach(p -> reach(p.get("schema"), schemas, reached));
            }
        }
        var bySchema = new TreeMap<String, Set<String>>();
        var count = 0;
        for (var name : reached) {
            var properties = schemas.get(name).path("properties");
            for (var property : properties.propertyNames()) {
                var schema = properties.get(property);
                var format = leaf(schema).path("format").asString("");
                if (!schema.path("readOnly").asBoolean(false)
                        && List.of("money", "rate", "factor").contains(format)
                        && !schema.has("x-sources")) {
                    bySchema.computeIfAbsent(name, _ -> new java.util.TreeSet<>())
                            .add(property);
                    count++;
                }
            }
        }
        var report = new StringBuilder();
        bySchema.forEach((schema, properties) -> report.append(schema)
                .append(": ")
                .append(String.join(", ", properties))
                .append('\n'));
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/amounts-unclassified.txt"), report.toString());
        assertThat(bySchema)
                .as(count
                        + " request amounts with no x-sources, by schema (the list is target/amounts-unclassified.txt)")
                .isEmpty();
    }

    /** What a property holds, in the order the missing list is written; none for what holds no value of its own. */
    private enum PropertyKind {
        AMOUNT("amount, rate or factor"),
        DATE("date"),
        BOOLEAN("boolean"),
        CHOICE("choice"),
        INTEGER("integer"),
        STRING("string"),
        ID("id");

        final String label;

        PropertyKind(String label) {
            this.label = label;
        }

        static @Nullable PropertyKind of(String name, JsonNode property, JsonNode schemas) {
            if (name.equals("_type") || name.equals("id") || name.equals("name")) {
                return null;
            }
            var leaf = leaf(property);
            if (leaf.has("$ref")) {
                var target = schemas.get(leaf.get("$ref").asString().substring("#/components/schemas/".length()));
                if (target.has("properties") || target.has("oneOf") || target.has("allOf")) {
                    return null;
                }
                leaf = target;
            }
            if (leaf.has("enum") || leaf.has("const")) {
                return CHOICE;
            }
            var type = leaf.path("type").asString("");
            return switch (type) {
                case "number" -> AMOUNT;
                case "integer" -> INTEGER;
                case "boolean" -> BOOLEAN;
                case "string" ->
                    leaf.path("format").asString("").equals("date")
                                    || leaf.path("pattern").asString("").equals("^\\d{4}-\\d{2}$")
                            ? DATE
                            : name.endsWith("Id") || name.endsWith("Ids") ? ID : STRING;
                default -> null;
            };
        }
    }

    /** The schemas a request's schema reaches, itself included, not through a read-only property. */
    private static void reach(JsonNode schema, JsonNode schemas, Set<String> reached) {
        if (schema == null) {
            return;
        }
        if (schema.has("$ref")) {
            var name = schema.get("$ref").asString().substring("#/components/schemas/".length());
            if (reached.add(name)) {
                var properties = schemas.get(name).path("properties");
                for (var property : properties.propertyNames()) {
                    if (!properties.get(property).path("readOnly").asBoolean(false)) {
                        reach(properties.get(property), schemas, reached);
                    }
                }
                for (var kind : List.of("oneOf", "anyOf", "allOf")) {
                    schemas.get(name).path(kind).forEach(of -> reach(of, schemas, reached));
                }
            }
            return;
        }
        reach(schema.get("items"), schemas, reached);
        reach(schema.get("additionalProperties"), schemas, reached);
        for (var kind : List.of("oneOf", "anyOf", "allOf")) {
            schema.path(kind).forEach(of -> reach(of, schemas, reached));
        }
    }

    private JsonNode live() throws Exception {
        return JsonMapper.shared()
                .readTree(mvc.perform(get("/v3/api-docs"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private enum Kind {
        MONEY("money"),
        RATE("rate"),
        FACTOR("factor");

        final String format;

        Kind(String format) {
            this.format = format;
        }

        static @Nullable Kind of(Class<?> type) {
            if (type == Money.class) {
                return MONEY;
            }
            if (type == Rate.class) {
                return RATE;
            }
            return type == Factor.class ? FACTOR : null;
        }
    }

    private interface PropertyVisit {
        void visit(String owner, Field field, JsonNode property) throws Exception;
    }

    /** Each field of a schema's type that is a property of it, with the property's schema. */
    private void eachProperty(PropertyVisit visit) throws Exception {
        var schemas = spec().get("components").get("schemas");
        var types = new TreeMap<String, Class<?>>();
        names.types().forEach((name, type) -> types.put(name, type.getRawClass()));
        names.aliases().forEach((name, type) -> types.put(name, type.getRawClass()));
        for (var entry : types.entrySet()) {
            var properties = schemas.path(entry.getKey()).path("properties");
            for (var c = entry.getValue(); c != null; c = c.getSuperclass()) {
                for (var field : c.getDeclaredFields()) {
                    if (properties.has(field.getName())) {
                        visit.visit(entry.getKey(), field, properties.get(field.getName()));
                    }
                }
            }
        }
    }

    /** The schema of a property's value: through its list's items and its map's values. */
    private static JsonNode leaf(JsonNode property) {
        if (property.has("items")) {
            return leaf(property.get("items"));
        }
        return property.has("additionalProperties") ? leaf(property.get("additionalProperties")) : property;
    }

    private static Class<?> valueClass(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            var arguments = parameterized.getActualTypeArguments();
            return valueClass(arguments[arguments.length - 1]);
        }
        return type instanceof Class<?> c ? c : Object.class;
    }

    private JsonNode spec() throws Exception {
        if (liveSpec == null) {
            var json = mvc.perform(get("/v3/api-docs"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            if (UPDATE) {
                Files.createDirectories(OPENAPI_JSON.getParent());
                Files.writeString(OPENAPI_JSON, json);
            }
            liveSpec = JsonMapper.shared().readTree(json);
        }
        return liveSpec;
    }

    private record Operation(String path, String method, JsonNode node) {

        String as() {
            return method + " " + path;
        }
    }

    private List<Operation> operations() throws Exception {
        var paths = spec().get("paths");
        var operations = new ArrayList<Operation>();
        for (var path : paths.propertyNames()) {
            for (var method : paths.get(path).propertyNames()) {
                operations.add(new Operation(path, method, paths.get(path).get(method)));
            }
        }
        return operations;
    }
}
