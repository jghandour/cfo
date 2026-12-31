package com.jagsits.financial;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawText;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import jakarta.validation.ConstraintValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Validates every structured Scope file in {@code src/main/resources/scope/<slug>.json}
 * (docs/testing.md, Structural rules):
 * <ul>
 *   <li>schema validity, slug matching filename and guide operation (or {@code planning}), unique entry IDs;
 *   <li>{@code REFUSED_BY_VALIDATION} entries name a real validator or calculator enforcing refusals and have an
 *       {@code invalid-*} scenario or test;
 *   <li>{@code unwiredFields} entries resolve to real non-static fields on existing DTO classes;
 *   <li>{@code DEFERRED} entries resolve to a live section or entry of {@code docs/roadmap.md};
 *   <li>{@code provisions} and {@code formLines} name valid {@link Act} and {@link Form} constants and exist in stored
 *       law texts where present;
 *   <li>any {@code docs/roadmap.md} section pointer in {@code src/main/resources/reference/} JSON files resolves to a
 *       live section or entry of {@code docs/roadmap.md}.
 * </ul>
 */
@Tag("rules")
class ScopeRulesTest implements WithAssertions {

    private static final Path SCOPE_DIR = Path.of("src/main/resources/scope");
    private static final Path GUIDE_DIR = Path.of("src/main/resources/guide");
    private static final Path REFERENCE_DIR = Path.of("src/main/resources/reference");
    private static final Path ROADMAP = Path.of("docs/roadmap.md");
    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios");
    private static final Path CITATIONS = Path.of("src/test/resources/citations.json");
    private static final Path LAW_DIR = Path.of("src/test/resources/law");
    private static final Path FORMS_DIR = Path.of("src/test/resources/forms");
    private static final Path FORM_MANIFESTS_DIR = Path.of("tools/citations/manifests/forms");
    private static final Path TEST_JAVA_DIR = Path.of("src/test/java");
    private static final Set<String> VALID_STATUSES = Set.of("OUT_OF_SCOPE", "DEFERRED");
    private static final Set<String> VALID_ENFORCEMENTS = Set.of("NO_FIELD", "REFUSED_BY_VALIDATION");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.+?)\\s*$");
    /** An entry of a list, numbered (Next) or not (a section's, the Backlog's), by its lead: up to "(" or ":". */
    private static final Pattern LIST_ITEM = Pattern.compile("^(?:\\d+\\.|-)\\s+([^(:]+)");

    private static final Pattern GUIDE_OP = Pattern.compile("^\\s*-\\s+([a-z0-9-]+)\\s*$");
    private static final Map<Path, String> TEST_PKG_CONTENT_CACHE = new HashMap<>();
    private static final Pattern ROADMAP_SECTION_REF =
            Pattern.compile("docs/roadmap\\.md(?:#([^\\s),.;\"]*)|\\s*,\\s*([^);.\"]+)|\\s*\\(([^)]*)\\))");

    @Test
    void everyScopeFileIsValidAndHonest() throws IOException {
        assertThat(Files.isDirectory(SCOPE_DIR))
                .as("src/main/resources/scope/ directory must exist")
                .isTrue();
        var files = listScopeFiles();
        assertThat(files).as("scope JSON files").isNotEmpty();

        var classes = ImportedClasses.main();
        var guideOperations = loadGuideOperations();
        var roadmapSections = loadRoadmapSections();
        var invalidScenariosByEndpoint = loadInvalidScenarioEndpoints();
        var lawTextCache = new HashMap<String, String>();
        var formTextCache = new HashMap<String, String>();
        var formManifestLines = loadFormManifestLines();
        var citations = Json.mapper().readTree(Files.readString(CITATIONS));

        var problems = new ArrayList<String>();
        for (var file : files) {
            var expectedSlug = file.getFileName().toString().replaceAll("\\.json$", "");
            var root = Json.mapper().readTree(Files.readString(file));
            validateScopeFile(
                    expectedSlug,
                    root,
                    classes,
                    guideOperations,
                    roadmapSections,
                    invalidScenariosByEndpoint,
                    citations,
                    formManifestLines,
                    lawTextCache,
                    formTextCache,
                    problems);
        }
        assertThat(problems).as("ScopeRulesTest violations").isEmpty();
    }

    /**
     * Every calculator area's guide section must have a matching {@code scope/<slug>.json} file so new areas cannot
     * omit structured scope metadata.
     */
    @Test
    void everyCalculatorAreaHasAScopeFile() throws IOException {
        var existingSlugs = new HashSet<String>();
        for (var file : listScopeFiles()) {
            existingSlugs.add(file.getFileName().toString().replaceAll("\\.json$", ""));
        }
        var missing = new TreeSet<String>();
        for (var area : RuleScopes.CALCULATOR_AREAS) {
            try (var files = Files.list(GUIDE_DIR.resolve(area))) {
                for (var file :
                        files.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                    var ops = loadGuideOperations(file);
                    boolean matched = ops.stream().anyMatch(existingSlugs::contains);
                    if (!matched) {
                        missing.add(file + " (operations " + ops + " match no scope/<slug>.json)");
                    }
                }
            }
        }
        assertThat(missing)
                .as("calculator guide sections missing a scope/<slug>.json file")
                .isEmpty();
    }

    /**
     * Every non-empty {@code scope/<slug>.json} must be matched by at least one guide section's {@code operations}
     * (with {@code planning.json} rendered on {@code projections}) so its entries actually render in the help page and
     * MCP guide.
     */
    @Test
    void everyNonEmptyScopeFileRendersInGuide() throws IOException {
        var guideOperations = loadGuideOperations();
        var unrendered = new TreeSet<String>();
        for (var file : listScopeFiles()) {
            var root = Json.mapper().readTree(Files.readString(file));
            if (root.path("entries").size() == 0) {
                continue;
            }
            var slug = root.path("slug").asString("");
            var renderedOperation = "planning".equals(slug) ? "projections" : slug;
            if (!guideOperations.contains(renderedOperation)) {
                unrendered.add(file.getFileName() + " (slug \"" + slug + "\" matched by no GuideSection.operations)");
            }
        }
        assertThat(unrendered)
                .as("non-empty scope/*.json files never rendered by any guide section")
                .isEmpty();
    }

    @Test
    void referenceNotesPointToLiveRoadmapSections() throws IOException {
        assertThat(Files.isDirectory(REFERENCE_DIR))
                .as("src/main/resources/reference/ directory must exist")
                .isTrue();
        var roadmapSections = loadRoadmapSections();
        var problems = new ArrayList<String>();
        try (var files = Files.walk(REFERENCE_DIR)) {
            for (var file :
                    files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                var relative = REFERENCE_DIR.relativize(file).toString();
                var root = Json.mapper().readTree(Files.readString(file));
                validateReferenceRoadmapPointers(relative, "", root, roadmapSections, problems);
            }
        }
        assertThat(problems)
                .as("stale docs/roadmap.md section pointers in reference JSON files")
                .isEmpty();
    }

    @Test
    void referenceNotesCheckCatchesStaleRoadmapPointers() {
        var roadmapSections = Set.of("annual upkeep", "backlog");
        String doc = "docs/" + "roadmap.md";
        var sampleJson = """
                {
                  "notes": {
                    "staleComma": "Pending enactment (%1$s, Personal tax).",
                    "staleMulti": "Confirm form (%1$s, Payroll, Upkeep and watches).",
                    "staleParens": "See %1$s (Missing Section).",
                    "staleAnchor": "Tracked at %1$s#missing-section.",
                    "validComma": "Tracked (%1$s, Annual upkeep).",
                    "validParens": "Tracked at %1$s (Annual upkeep).",
                    "validAnchor": "Tracked at %1$s#annual-upkeep.",
                    "bareFollowingClause": "Confirm when published (%1$s), and update quarterly.",
                    "bareTrailing": "Confirm when published, %1$s)."
                  }
                }
                """.formatted(doc);
        var problems = new ArrayList<String>();
        validateReferenceRoadmapPointers(
                "sample.json", "", Json.mapper().readTree(sampleJson), roadmapSections, problems);
        assertThat(problems).hasSize(4);
        assertThat(problems).anyMatch(p -> p.contains("notes.staleComma") && p.contains("Personal tax"));
        assertThat(problems).anyMatch(p -> p.contains("notes.staleMulti") && p.contains("Payroll, Upkeep and watches"));
        assertThat(problems).anyMatch(p -> p.contains("notes.staleParens") && p.contains("Missing Section"));
        assertThat(problems).anyMatch(p -> p.contains("notes.staleAnchor") && p.contains("#missing-section"));
    }

    @Test
    void validationCatchesBrokenScopeEntries() throws IOException {
        var classes = ImportedClasses.main();
        var guideOperations = loadGuideOperations();
        var roadmapSections = loadRoadmapSections();
        var invalidScenarios = loadInvalidScenarioEndpoints();
        var citations = Json.mapper().readTree(Files.readString(CITATIONS));
        var brokenJson = """
                {
                  "slug": "estate-probate",
                  "entries": [
                    {
                      "id": "bad-entry",
                      "status": "DEFERRED",
                      "provisions": [{ "act": "NOT_AN_ACT", "section": "999" }],
                      "formLines": [{ "form": "NOT_A_FORM", "line": "1" }],
                      "unwiredFields": ["com.jagsits.financial.estate.ProbateCalculator$ProbateRequest.noSuchField"],
                      "enforcement": "REFUSED_BY_VALIDATION",
                      "validator": "com.jagsits.financial.NonExistentValidator",
                      "roadmap": "Section That Does Not Exist",
                      "behavior": "Refused.",
                      "reason": "Test."
                    }
                  ]
                }
                """;
        var problems = new ArrayList<String>();
        validateScopeFile(
                "estate-probate",
                Json.mapper().readTree(brokenJson),
                classes,
                guideOperations,
                roadmapSections,
                invalidScenarios,
                citations,
                Map.of(),
                new HashMap<>(),
                new HashMap<>(),
                problems);
        assertThat(problems).anyMatch(p -> p.contains("unknown Act"));
        assertThat(problems).anyMatch(p -> p.contains("unknown Form"));
        assertThat(problems).anyMatch(p -> p.contains("noSuchField"));
        assertThat(problems).anyMatch(p -> p.contains("NonExistentValidator"));
        assertThat(problems).anyMatch(p -> p.contains("Section That Does Not Exist"));
    }

    /** Loads all {@code unwiredFields} declared across every {@code scope/*.json} file. */
    static Set<String> allUnwiredFields() throws IOException {
        var fields = new TreeSet<String>();
        if (!Files.isDirectory(SCOPE_DIR)) {
            return fields;
        }
        for (var file : listScopeFiles()) {
            var root = Json.mapper().readTree(Files.readString(file));
            for (var entry : root.path("entries")) {
                for (var field : entry.path("unwiredFields")) {
                    var value = field.asString("");
                    if (!value.isBlank()) {
                        fields.add(value);
                    }
                }
            }
        }
        return fields;
    }

    /** Returns slugs whose {@code scope/<slug>.json} already has at least one migrated entry. */
    static Set<String> migratedSlugs() throws IOException {
        var slugs = new HashSet<String>();
        if (!Files.isDirectory(SCOPE_DIR)) {
            return slugs;
        }
        for (var file : listScopeFiles()) {
            var root = Json.mapper().readTree(Files.readString(file));
            if (root.path("entries").size() > 0) {
                slugs.add(root.path("slug").asString(""));
            }
        }
        return slugs;
    }

    private static void validateScopeFile(
            String expectedSlug,
            JsonNode root,
            JavaClasses classes,
            Set<String> guideOperations,
            Set<String> roadmapSections,
            Set<String> invalidScenarioEndpoints,
            JsonNode citations,
            Map<String, Set<String>> formManifestLines,
            Map<String, String> lawTextCache,
            Map<String, String> formTextCache,
            List<String> problems)
            throws IOException {
        var slug = root.path("slug").asString("");
        if (!slug.equals(expectedSlug)) {
            problems.add(expectedSlug + ".json: slug \"" + slug + "\" does not match filename");
        }
        if (!slug.equals("planning") && !guideOperations.contains(slug)) {
            problems.add(expectedSlug + ".json: slug \"" + slug + "\" is not in any GuideSection.operations");
        }
        if (!root.path("entries").isArray()) {
            problems.add(expectedSlug + ".json: missing entries array");
            return;
        }
        var seenIds = new HashSet<String>();
        for (var entry : root.path("entries")) {
            var id = entry.path("id").asString("");
            var prefix = expectedSlug + ".json[" + id + "]: ";
            if (id.isBlank()) {
                problems.add(expectedSlug + ".json: entry has blank id");
            } else if (!seenIds.add(id)) {
                problems.add(prefix + "duplicate id");
            }
            var status = entry.path("status").asString("");
            if (!VALID_STATUSES.contains(status)) {
                problems.add(prefix + "invalid status \"" + status + "\"");
            }
            var enforcement = entry.path("enforcement").asString("");
            if (!VALID_ENFORCEMENTS.contains(enforcement)) {
                problems.add(prefix + "invalid enforcement \"" + enforcement + "\"");
            }
            if (entry.path("behavior").asString("").isBlank()) {
                problems.add(prefix + "blank behavior");
            }
            if (entry.path("reason").asString("").isBlank()) {
                problems.add(prefix + "blank reason");
            }
            if ("DEFERRED".equals(status)) {
                var roadmap = entry.path("roadmap").asString("");
                if (roadmap.isBlank()) {
                    problems.add(prefix + "DEFERRED entry must name its docs/roadmap.md section");
                } else if (!matchesRoadmapSection(roadmap, roadmapSections)) {
                    problems.add(prefix + "DEFERRED roadmap section not found in docs/roadmap.md: \"" + roadmap + "\"");
                }
            }
            if ("REFUSED_BY_VALIDATION".equals(enforcement)) {
                var validator = entry.path("validator").asString("");
                if (validator.isBlank()) {
                    problems.add(prefix + "REFUSED_BY_VALIDATION entry must name a validator or calculator class");
                } else if (!classes.contain(validator)) {
                    problems.add(prefix + "validator class not found: " + validator);
                } else {
                    var cls = classes.get(validator);
                    if (!isRefusalSource(cls, classes)) {
                        problems.add(prefix + "validator " + validator
                                + " is neither a ConstraintValidator, @Constraint, nor throws InvalidRequestException");
                    }
                    if (!hasInvalidScenarioOrValidatorTest(expectedSlug, cls, invalidScenarioEndpoints)) {
                        problems.add(prefix + "no invalid-* scenario for " + expectedSlug
                                + " and no unit test referencing " + cls.getPackageName());
                    }
                }
            }
            for (var fieldNode : entry.path("unwiredFields")) {
                var ref = fieldNode.asString("");
                int dot = ref.lastIndexOf('.');
                if (dot <= 0 || dot == ref.length() - 1) {
                    problems.add(prefix + "invalid unwiredFields reference \"" + ref + "\"");
                    continue;
                }
                var className = ref.substring(0, dot);
                var fieldName = ref.substring(dot + 1);
                if (!classes.contain(className)) {
                    problems.add(prefix + "unwiredFields class not found: " + className);
                    continue;
                }
                var target = classes.get(className);
                var field = target.tryGetField(fieldName);
                if (field.isEmpty() || field.get().getModifiers().contains(JavaModifier.STATIC)) {
                    problems.add(prefix + "unwiredFields field not found on " + className + ": " + fieldName);
                }
            }
            for (var prov : entry.path("provisions")) {
                var actName = prov.path("act").asString("");
                var section = prov.path("section").asString("");
                try {
                    Act.valueOf(actName);
                } catch (IllegalArgumentException e) {
                    problems.add(prefix + "unknown Act \"" + actName + "\"");
                    continue;
                }
                if (section.isBlank()) {
                    problems.add(prefix + "blank provision section for " + actName);
                } else {
                    var actNode = citations.path("acts").path(actName);
                    var lawSlug = actNode.path("law").asString("");
                    if (!lawSlug.isBlank()) {
                        var text = lawTextCache.computeIfAbsent(lawSlug, ScopeRulesTest::readStoredLaw);
                        var sectionNumber =
                                section.replaceFirst("^s\\.\\s*", "").split("[(\\[\\s]", -1)[0];
                        if (!text.isEmpty() && !sectionNumber.isBlank()) {
                            var bounded = Pattern.compile("(?<![0-9.])" + Pattern.quote(sectionNumber) + "(?![0-9.])");
                            if (!bounded.matcher(text).find()) {
                                problems.add(prefix + "section " + section + " not found in stored law " + lawSlug);
                            }
                        }
                    }
                }
            }
            for (var fl : entry.path("formLines")) {
                var formName = fl.path("form").asString("");
                var line = fl.path("line").asString("");
                try {
                    Form.valueOf(formName);
                } catch (IllegalArgumentException e) {
                    problems.add(prefix + "unknown Form \"" + formName + "\"");
                    continue;
                }
                if (line.isBlank()) {
                    problems.add(prefix + "blank form line for " + formName);
                    continue;
                }
                var formNode = citations.path("forms").path(formName);
                var formSlug = formNode.path("form").asString("");
                if (!formSlug.isBlank()) {
                    var formText = formTextCache.computeIfAbsent(formSlug, ScopeRulesTest::readStoredForm);
                    var guideSlug = formNode.path("guide").asString("");
                    var guideText = guideSlug.isBlank()
                            ? ""
                            : formTextCache.computeIfAbsent(guideSlug, ScopeRulesTest::readStoredForm);
                    if (formText.isEmpty() && guideText.isEmpty()) {
                        problems.add(prefix + "stored form file not found for " + formName + " (" + formSlug + ")");
                        continue;
                    }
                    boolean inManifest =
                            formManifestLines.getOrDefault(formName, Set.of()).contains(line);
                    boolean inCitations = formNode.path("lines").has(line);
                    if (!inManifest && !inCitations && !formLineExists(line, formText, guideText)) {
                        problems.add(prefix + "form line " + formName + " " + line
                                + " not found in manifest, citations, or stored form " + formSlug);
                    }
                }
            }
        }
    }

    private static boolean isRefusalSource(JavaClass cls, JavaClasses classes) {
        if (cls.isAssignableTo(ConstraintValidator.class)) {
            return true;
        }
        if (cls.isAnnotation() && cls.isAnnotatedWith(jakarta.validation.Constraint.class)) {
            return true;
        }
        if (cls.isInterface()) {
            return classes.stream()
                    .filter(c -> !c.isInterface()
                            && c.getPackageName().equals(cls.getPackageName())
                            && c.isAssignableTo(cls.getName()))
                    .anyMatch(c -> c.getDirectDependenciesFromSelf().stream()
                            .anyMatch(d -> d.getTargetClass().isEquivalentTo(InvalidRequestException.class)));
        }
        return cls.getDirectDependenciesFromSelf().stream()
                .anyMatch(d -> d.getTargetClass().isEquivalentTo(InvalidRequestException.class));
    }

    private static boolean hasInvalidScenarioOrValidatorTest(
            String slug, JavaClass validator, Set<String> invalidScenarioEndpoints) throws IOException {
        for (var candidate : scenarioSlugCandidates(slug)) {
            if (invalidScenarioEndpoints.contains(candidate)) {
                return true;
            }
        }
        var pkgDir = TEST_JAVA_DIR.resolve(validator.getPackageName().replace('.', '/'));
        if (!Files.isDirectory(pkgDir)) {
            return false;
        }
        var outer = validator;
        while (outer.getEnclosingClass().isPresent()) {
            outer = outer.getEnclosingClass().get();
        }
        var validatorSimpleName = outer.getSimpleName();
        var pkgContent = TEST_PKG_CONTENT_CACHE.computeIfAbsent(pkgDir, ScopeRulesTest::readAllJavaIn);
        return pkgContent.contains(validatorSimpleName);
    }

    private static String readAllJavaIn(Path pkgDir) {
        var sb = new StringBuilder();
        try (var files = Files.walk(pkgDir)) {
            for (var file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                sb.append(Files.readString(file)).append('\n');
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return sb.toString();
    }

    private static List<String> scenarioSlugCandidates(String slug) {
        var candidates = new ArrayList<String>();
        candidates.add(slug);
        if (slug.equals("planning")) {
            candidates.add("projections");
        }
        for (var prefix : List.of(
                "personal-benefit-oas-",
                "personal-benefit-",
                "personal-registered-",
                "personal-",
                "corporate-",
                "estate-",
                "real-property-")) {
            if (slug.startsWith(prefix)) {
                candidates.add(slug.substring(prefix.length()));
            }
        }
        return candidates;
    }

    private static boolean formLineExists(String line, String formText, String guideText) {
        if (containsBounded(formText, line) || containsBounded(guideText, line)) {
            return true;
        }
        // Multi-word form references (e.g. "Part 4 line 5", "Part C (a)", "line 2 column 3"): verify the heading or
        // numeric line code appears in the stored form/guide.
        var partMatch = Pattern.compile(
                        "(?i)\\b(Part\\s+[0-9A-Za-z]+|Step\\s+[0-9A-Za-z]+|Section\\s+[0-9A-Za-z]+|Area\\s+[0-9A-Za-z]+)")
                .matcher(line);
        if (partMatch.find()) {
            var part = partMatch.group(1);
            return containsBounded(formText, part) || containsBounded(guideText, part);
        }
        var lineMatch = Pattern.compile("(?i)\\bline\\s+([0-9A-Za-z]+)").matcher(line);
        if (lineMatch.find()) {
            var code = lineMatch.group(1);
            return containsBounded(formText, code) || containsBounded(guideText, code);
        }
        return false;
    }

    private static boolean containsBounded(String text, String token) {
        if (text.isEmpty() || token.isBlank()) {
            return false;
        }
        return Pattern.compile("(?i)(?<![0-9A-Za-z])" + Pattern.quote(token) + "(?![0-9A-Za-z])")
                .matcher(text)
                .find();
    }

    private static Map<String, Set<String>> loadFormManifestLines() throws IOException {
        var byForm = new HashMap<String, Set<String>>();
        if (!Files.isDirectory(FORM_MANIFESTS_DIR)) {
            return byForm;
        }
        try (var files = Files.list(FORM_MANIFESTS_DIR)) {
            for (var file :
                    files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                var root = Json.mapper().readTree(Files.readString(file));
                var form = root.path("form").asString("");
                if (form.isBlank()) {
                    continue;
                }
                var lines = byForm.computeIfAbsent(form, _ -> new HashSet<>());
                for (var entry : root.path("lines")) {
                    lines.add(entry.asString(""));
                }
            }
        }
        return byForm;
    }

    private static String readStoredForm(String formSlug) {
        var pattern = Pattern.quote(formSlug) + "-[^/]+\\.txt";
        try (var files = Files.list(FORMS_DIR)) {
            var found = files.filter(p -> p.getFileName().toString().matches(pattern))
                    .sorted()
                    .findFirst();
            return found.isPresent() ? LawText.normalized(Files.readString(found.get())) : "";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String readStoredLaw(String lawSlug) {
        var pattern = Pattern.quote(lawSlug) + "-\\d{4}-\\d{2}-\\d{2}\\.(?:txt|xml)";
        try (var files = Files.list(LAW_DIR)) {
            var found = files.filter(p -> p.getFileName().toString().matches(pattern))
                    .sorted()
                    .findFirst();
            return found.isPresent() ? LawText.normalized(LawText.read(found.get())) : "";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Path> listScopeFiles() throws IOException {
        try (var files = Files.list(SCOPE_DIR)) {
            return files.filter(f -> f.toString().endsWith(".json")).sorted().toList();
        }
    }

    private static Set<String> loadGuideOperations() throws IOException {
        var ops = new HashSet<String>();
        try (var files = Files.walk(GUIDE_DIR)) {
            for (var file : files.filter(f -> f.toString().endsWith(".md")).toList()) {
                ops.addAll(loadGuideOperations(file));
            }
        }
        return ops;
    }

    private static Set<String> loadGuideOperations(Path file) throws IOException {
        var ops = new HashSet<String>();
        var lines = Files.readAllLines(file);
        if (lines.isEmpty() || !lines.getFirst().equals("---")) {
            return ops;
        }
        boolean inOps = false;
        for (int i = 1; i < lines.size(); i++) {
            var line = lines.get(i);
            if (line.equals("---")) {
                break;
            }
            if (line.startsWith("operations:")) {
                inOps = true;
            } else if (!line.startsWith(" ") && !line.startsWith("\t")) {
                inOps = false;
            } else if (inOps) {
                var m = GUIDE_OP.matcher(line);
                if (m.matches()) {
                    ops.add(m.group(1));
                }
            }
        }
        return ops;
    }

    private static void validateReferenceRoadmapPointers(
            String file, String jsonPath, JsonNode node, Set<String> roadmapSections, List<String> problems) {
        if (node.isObject()) {
            for (var entry : node.properties()) {
                var childPath = jsonPath.isEmpty() ? entry.getKey() : jsonPath + "." + entry.getKey();
                validateReferenceRoadmapPointers(file, childPath, entry.getValue(), roadmapSections, problems);
            }
            return;
        }
        if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                validateReferenceRoadmapPointers(
                        file, jsonPath + "[" + i + "]", node.get(i), roadmapSections, problems);
            }
            return;
        }
        if (!node.isString()) {
            return;
        }
        var text = node.asString("");
        if (!text.contains("docs/roadmap.md")) {
            return;
        }
        var matcher = ROADMAP_SECTION_REF.matcher(text);
        while (matcher.find()) {
            if (matcher.group(1) != null) {
                var anchor = matcher.group(1);
                if (!matchesRoadmapAnchor(anchor, roadmapSections)) {
                    problems.add(file + " (" + jsonPath + "): docs/roadmap.md anchor not found: \"#" + anchor + "\"");
                }
            } else {
                var sectionRef = matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
                if (sectionRef == null || !matchesRoadmapReference(sectionRef, roadmapSections)) {
                    problems.add(file + " (" + jsonPath + "): docs/roadmap.md section not found: \""
                            + (sectionRef == null ? "" : sectionRef.trim()) + "\"");
                }
            }
        }
    }

    private static boolean matchesRoadmapReference(String reference, Set<String> roadmapSections) {
        if (matchesRoadmapSection(reference, roadmapSections)) {
            return true;
        }
        if (!reference.contains(",")) {
            return false;
        }
        for (var part : reference.split(",", -1)) {
            if (!matchesRoadmapSection(part, roadmapSections)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesRoadmapSection(String reference, Set<String> roadmapSections) {
        var key = reference.trim().toLowerCase(Locale.ROOT);
        return !key.isEmpty() && roadmapSections.stream().anyMatch(s -> s.equals(key) || s.startsWith(key));
    }

    private static boolean matchesRoadmapAnchor(String anchor, Set<String> roadmapSections) {
        var key = anchor.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) {
            return false;
        }
        return roadmapSections.stream()
                .anyMatch(s -> s.equals(key) || slugify(s).equals(key));
    }

    private static String slugify(String heading) {
        return heading.replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static Set<String> loadRoadmapSections() throws IOException {
        var sections = new HashSet<String>();
        for (var line : Files.readAllLines(ROADMAP)) {
            var h = HEADING.matcher(line);
            if (h.matches()) {
                sections.add(h.group(1).trim().toLowerCase(Locale.ROOT));
            }
            var item = LIST_ITEM.matcher(line);
            if (item.find()) {
                sections.add(item.group(1).trim().toLowerCase(Locale.ROOT));
            }
        }
        return sections;
    }

    private static Set<String> loadInvalidScenarioEndpoints() throws IOException {
        var endpoints = new HashSet<String>();
        try (var paths = Files.walk(SCENARIOS)) {
            paths.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith("invalid-"))
                    .forEach(p -> {
                        var rel = SCENARIOS.relativize(p);
                        if (rel.getNameCount() >= 2) {
                            endpoints.add(rel.getName(0).toString());
                        }
                    });
        }
        return endpoints;
    }
}
