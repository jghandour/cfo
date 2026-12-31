package com.jagsits.financial;

import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawText;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.io.IOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Each form line and provision the code cites is in {@code citations.json} as its source words it, and every quote and
 * provision's words are in the law's text stored in {@code src/test/resources/law}
 * ({@code node tools/citations/download.mjs}; the build doesn't download), and every form line's quote in its form's text
 * stored in {@code src/test/resources/forms}, where citations.json names it. A name changed in the code, a citation added
 * without reading its source, or an entry nothing cites any more fails here.
 */
@Tag("rules")
class CitationsTest implements WithAssertions {

    private static final Path CITATIONS = Path.of("src/test/resources/citations.json");

    private static final Pattern ELLIPSIS = Pattern.compile("\\s*(?:\\.\\.\\.|…)\\s*");

    private static final Path LAW = Path.of("src/test/resources/law");

    private static final Path FORMS = Path.of("src/test/resources/forms");

    private static final Path REFERENCE = Path.of("src/main/resources/reference");

    private static final Path MANIFESTS = Path.of("tools/citations/manifests");

    private static final Path SCOPE = Path.of("src/main/resources/scope");

    /**
     * Where statutes and regulations are published (Parliament's and Ontario's bills as passed among them): a reference
     * file's source there is the law itself.
     */
    private static final List<String> LEGISLATION = List.of(
            "https://laws-lois.justice.gc.ca/",
            "https://www.ontario.ca/laws/",
            "https://www.ola.org/en/legislative-business/bills/",
            "https://www.parl.ca/");

    /** The code's form lines, "FORM line", each with its name (SourceNamesTest: one name each). */
    private static Map<String, String> citedLines() {
        return ImportedClasses.mainFieldsAndMethods().stream()
                .flatMap(e -> Arrays.stream(e.getAnnotationsByType(FormLine.class)))
                .collect(toMap(l -> l.form() + " " + l.line(), FormLine::name, (a, _) -> a, TreeMap::new));
    }

    /** The code's provisions, "ACT section", each with its name. */
    private static Map<String, String> citedProvisions() {
        return ImportedClasses.mainFieldsAndMethods().stream()
                .flatMap(e -> Arrays.stream(e.getAnnotationsByType(Statute.class)))
                .collect(toMap(s -> s.act() + " " + s.section(), Statute::name, (a, _) -> a, TreeMap::new));
    }

    /** citations.json's entries of a kind ("forms", their "lines"; "acts", their "provisions") by the same key. */
    private static Map<String, JsonNode> recorded(JsonNode root, String kind, String entries) {
        var recorded = new TreeMap<String, JsonNode>();
        root.path(kind)
                .properties()
                .forEach(source -> source.getValue()
                        .path(entries)
                        .properties()
                        .forEach(entry -> recorded.put(source.getKey() + " " + entry.getKey(), entry.getValue())));
        return recorded;
    }

    /** Each reference file's sources, "path: name", with the url of each. */
    private static Map<String, String> referenceSources() throws IOException {
        var sources = new TreeMap<String, String>();
        try (var paths = Files.walk(REFERENCE)) {
            for (var path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
                var file = REFERENCE.relativize(path).toString().replace('\\', '/');
                Json.mapper()
                        .readTree(Files.readString(path))
                        .path("sources")
                        .forEach(source -> sources.put(
                                file + ": " + source.path("name").asString(""),
                                source.path("url").asString("")));
            }
        }
        return sources;
    }

    /** citations.json's references: each statute a reference file cites, "path: name", with the provisions it names. */
    private static Map<String, List<String>> referenced(JsonNode root) {
        var referenced = new TreeMap<String, List<String>>();
        root.path("references")
                .properties()
                .forEach(file -> file.getValue().properties().forEach(source -> {
                    var provisions = new ArrayList<String>();
                    source.getValue().forEach(provision -> provisions.add(provision.asString("")));
                    referenced.put(file.getKey() + ": " + source.getKey(), provisions);
                }));
        return referenced;
    }

    /** As tools/citations/law.mjs writes the text: whitespace collapsed, no space before closing punctuation. */
    private static String normalized(String text) {
        return LawText.normalized(text);
    }

    /** Whether the quote's pieces, between its ellipses ("..."), aren't all in the text in order. */
    private static boolean misquotes(String text, String quote) {
        var from = 0;
        for (var piece : ELLIPSIS.splitAsStream(quote).toList()) {
            if (piece.isEmpty()) continue;
            var at = text.indexOf(piece, from);
            if (at < 0) return true;
            from = at + piece.length();
        }
        return false;
    }

    /** An act's stored text: its one file, law/&lt;law&gt;-&lt;version date&gt;.(txt|xml). */
    private Path lawFile(String act, JsonNode source) throws IOException {
        var pattern = Pattern.quote(source.path("law").asString("")) + "-\\d{4}-\\d{2}-\\d{2}\\.(?:txt|xml)";
        try (var files = Files.list(LAW)) {
            var found = files.filter(p -> p.getFileName().toString().matches(pattern))
                    .toList();
            assertThat(found).as("the stored text of " + act).hasSize(1);
            return found.getFirst();
        }
    }

    /** Plain text of a stored law file; parses Justice Canada LIMS XML unmodified via StAX. */
    private static String readLaw(Path file) throws IOException {
        return LawText.read(file);
    }

    private static JsonNode root() throws IOException {
        return Json.mapper().readTree(Files.readString(CITATIONS));
    }

    @Test
    void eachFormLineIsAsItsFormWordsIt() throws IOException {
        check(citedLines(), recorded(root(), "forms", "lines"), List.of("quote"), Set.of());
    }

    /**
     * A provision's quote names it; its words are what sets the rate, threshold or formula the code applies, or a
     * reference file holds.
     */
    @Test
    void eachProvisionIsAsItsActWordsIt() throws IOException {
        var root = root();
        var recorded = recorded(root, "acts", "provisions");
        var referenced = new TreeSet<String>();
        referenced(root).values().forEach(referenced::addAll);
        assertThat(referenced.stream().filter(key -> !recorded.containsKey(key)).toList())
                .as("named by a reference file's source but not in citations.json")
                .isEmpty();
        check(citedProvisions(), recorded, List.of("quote", "words"), referenced);
    }

    /** A reference is to a statute its file cites, and names at least one provision of it. */
    @Test
    void eachReferenceIsToAStatuteItsFileCites() throws IOException {
        var sources = referenceSources();
        var wrong = referenced(root()).entrySet().stream()
                .filter(e -> e.getValue().isEmpty()
                        || !sources.containsKey(e.getKey())
                        || LEGISLATION.stream().noneMatch(sources.get(e.getKey())::startsWith))
                .map(Map.Entry::getKey)
                .toList();
        assertThat(wrong)
                .as("references naming no provision, or no statute source of their file")
                .isEmpty();
    }

    /** A reference file's source that is a statute or regulation names its provisions, their words recorded. */
    @Test
    void eachStatuteAReferenceFileCitesNamesItsProvisions() throws IOException {
        var referenced = referenced(root());
        var unnamed = referenceSources().entrySet().stream()
                .filter(e -> LEGISLATION.stream().anyMatch(e.getValue()::startsWith))
                .map(Map.Entry::getKey)
                .filter(source -> !referenced.containsKey(source))
                .toList();
        assertThat(unnamed)
                .as("statutes reference files cite without their provisions in citations.json")
                .isEmpty();
    }

    /** The law's text is stored at the version citations.json says it read, and holds every quote and the words. */
    @Test
    void eachQuoteAndWordsAreInTheStoredLaw() throws IOException {
        var acts = new ArrayList<>(root().path("acts").properties());
        var problems = acts.parallelStream()
                .flatMap(act -> {
                    try {
                        var source = act.getValue();
                        var file = lawFile(act.getKey(), source);
                        var text = normalized(readLaw(file));
                        var version = source.path("version").asString("");
                        var stored = file.getFileName()
                                .toString()
                                .replaceAll(".*-(\\d{4}-\\d{2}-\\d{2})\\.(?:txt|xml)", "$1");
                        var local = new ArrayList<String>();
                        if (version.startsWith("current to ") && !version.equals("current to " + stored)) {
                            local.add(act.getKey() + ": citations.json read \"" + version + "\", the stored text is "
                                    + stored);
                        }
                        for (var provision : source.path("provisions").properties()) {
                            for (var field : List.of("quote", "words")) {
                                var recorded = provision.getValue().path(field).asString("");
                                if (!recorded.isBlank() && misquotes(text, normalized(recorded))) {
                                    local.add(act.getKey() + " " + provision.getKey() + " " + field + ": \"" + recorded
                                            + "\" isn't in " + file.getFileName());
                                }
                            }
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .toList();
        assertThat(problems).as("quotes and words not in the stored law").isEmpty();
    }

    /**
     * A form whose text is stored (its {@code form}, and its {@code guide} where it has one) holds every line's quote.
     */
    @Test
    void eachFormQuoteIsInTheStoredForm() throws IOException {
        var problems = new ArrayList<String>();
        for (var form : root().path("forms").properties()) {
            var source = form.getValue();
            if (!source.has("form")) continue;
            var file = storedForm(form.getKey(), source.path("form").asString(""));
            if (source.has("guide")) {
                storedForm(form.getKey(), source.path("guide").asString(""));
            }
            var text = normalized(Files.readString(file));
            for (var line : source.path("lines").properties()) {
                var quote = line.getValue().path("quote").asString("");
                if (misquotes(text, normalized(quote))) {
                    problems.add(
                            form.getKey() + " " + line.getKey() + ": \"" + quote + "\" isn't in " + file.getFileName());
                }
            }
        }
        assertThat(problems).as("quotes not in the stored form").isEmpty();
    }

    /** A form's stored text: its one file, forms/&lt;name&gt;-&lt;edition yyyy-mm, or yyyy&gt;.txt. */
    private Path storedForm(String form, String name) throws IOException {
        var pattern = Pattern.quote(name) + "-\\d{4}(-\\d{2})?\\.txt";
        try (var files = Files.list(FORMS)) {
            var found = files.filter(p -> p.getFileName().toString().matches(pattern))
                    .toList();
            assertThat(found).as("the stored text of " + form + ": " + name).hasSize(1);
            return found.getFirst();
        }
    }

    @Test
    void eachSourceSaysWhereAndWhenItWasRead() throws IOException {
        var incomplete = new ArrayList<String>();
        for (var kind : List.of("forms", "acts")) {
            root().path(kind)
                    .properties()
                    .forEach(source -> Stream.of("url", "version", "read")
                            .filter(field ->
                                    source.getValue().path(field).asString("").isBlank())
                            .forEach(field -> incomplete.add(source.getKey() + ": no " + field)));
        }
        assertThat(incomplete).isEmpty();
    }

    private static final String FORM_LINE_DESC = "Lcom/jagsits/financial/common/form/FormLine;";
    private static final String FORM_LINE_LIST_DESC = "Lcom/jagsits/financial/common/form/FormLine$List;";

    /**
     * {@link FormLine#precision()} is only for money amounts: non-Money fields and methods never set
     * {@code precision = ...} explicitly, and dollar-amount form lines are never bound to {@code boolean} or date
     * fields (docs/testing.md, Structural rules).
     */
    @Test
    void formLinePrecisionOnlyOnMoneyAndDollarLinesNotOnDatesOrBooleans() throws IOException {
        var elements = ImportedClasses.mainFieldsAndMethods();
        var byJurisdictionTargets = new ArrayList<FormLineByJurisdiction>();
        var moneyLines = new HashSet<String>();
        for (var element : elements) {
            var byJ = element.getAnnotation(FormLineByJurisdiction.class);
            if (byJ != null) {
                byJurisdictionTargets.add(byJ);
            }
            if (holdsMoney(elementType(element))) {
                for (var ann : element.getAnnotationsByType(FormLine.class)) {
                    moneyLines.add(ann.form() + " " + ann.line());
                }
            }
        }
        var explicitPrecision = explicitFormLinePrecisions();
        var violations = new TreeSet<String>();
        for (var element : elements) {
            var annotations = element.getAnnotationsByType(FormLine.class);
            if (annotations.length == 0) {
                continue;
            }
            if (element instanceof Method m && isFormLineByJurisdictionTarget(m, byJurisdictionTargets)) {
                continue;
            }
            var type = elementType(element);
            if (holdsMoney(type)) {
                continue;
            }
            var id = memberId(element);
            if (explicitPrecision.contains(id)) {
                violations.add(id + ": explicit @FormLine precision on " + simpleTypeName(type));
            }
            if (isDateOrBoolean(type)) {
                for (var ann : annotations) {
                    var key = ann.form() + " " + ann.line();
                    if (ann.precision() == Precision.DOLLARS || moneyLines.contains(key)) {
                        violations.add(id + ": dollar/money line " + key + " on " + simpleTypeName(type));
                    }
                }
            }
        }
        assertThat(violations).as("@FormLine type safety violations").isEmpty();
    }

    private static boolean isFormLineByJurisdictionTarget(Method method, List<FormLineByJurisdiction> targets) {
        for (var target : targets) {
            if (method.getName().equals(target.method()) && target.by().isAssignableFrom(method.getDeclaringClass())) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> explicitFormLinePrecisions() throws IOException {
        var classesDir = Path.of("target/classes/com/jagsits/financial");
        List<Path> classFiles;
        try (var paths = Files.walk(classesDir)) {
            classFiles = paths.filter(p -> p.toString().endsWith(".class")).toList();
        }
        return classFiles.parallelStream()
                .flatMap(file -> {
                    try {
                        var model = ClassFile.of().parse(file);
                        var owner = model.thisClass().asInternalName().replace('/', '.');
                        var local = new ArrayList<String>();
                        for (var field : model.fields()) {
                            if (hasExplicitPrecision(field.findAttribute(Attributes.runtimeVisibleAnnotations()))) {
                                local.add(owner + "." + field.fieldName().stringValue());
                            }
                        }
                        for (var method : model.methods()) {
                            if (hasExplicitPrecision(method.findAttribute(Attributes.runtimeVisibleAnnotations()))) {
                                local.add(owner + "." + method.methodName().stringValue());
                            }
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .collect(java.util.stream.Collectors.toSet());
    }

    private static boolean hasExplicitPrecision(
            Optional<java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute> attr) {
        if (attr.isEmpty()) {
            return false;
        }
        for (var ann : attr.get().annotations()) {
            var desc = ann.className().stringValue();
            if (desc.equals(FORM_LINE_DESC) && setsPrecision(ann)) {
                return true;
            }
            if (desc.equals(FORM_LINE_LIST_DESC)) {
                for (var elem : ann.elements()) {
                    if (elem.value() instanceof AnnotationValue.OfArray array) {
                        for (var item : array.values()) {
                            if (item instanceof AnnotationValue.OfAnnotation nested
                                    && setsPrecision(nested.annotation())) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean setsPrecision(Annotation ann) {
        for (AnnotationElement element : ann.elements()) {
            if (element.name().stringValue().equals("precision")) {
                return true;
            }
        }
        return false;
    }

    private static Type elementType(AnnotatedElement element) {
        return switch (element) {
            case Field f -> f.getGenericType();
            case Method m -> m.getGenericReturnType();
            default -> Object.class;
        };
    }

    private static String memberId(AnnotatedElement element) {
        return switch (element) {
            case Field f -> f.getDeclaringClass().getName() + "." + f.getName();
            case Method m -> m.getDeclaringClass().getName() + "." + m.getName();
            default -> element.toString();
        };
    }

    private static boolean holdsMoney(Type type) {
        if (type instanceof Class<?> c) {
            return c == Money.class || c == WorkingMoney.class || c == BigDecimal.class;
        }
        if (type instanceof ParameterizedType pt) {
            for (var arg : pt.getActualTypeArguments()) {
                if (holdsMoney(arg)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isDateOrBoolean(Type type) {
        if (type instanceof Class<?> c) {
            return c == boolean.class
                    || c == Boolean.class
                    || c == LocalDate.class
                    || c == Year.class
                    || c == YearMonth.class;
        }
        return false;
    }

    private static String simpleTypeName(Type type) {
        return type instanceof Class<?> c ? c.getSimpleName() : type.getTypeName();
    }

    private static final Pattern DOC_CITATION = Pattern.compile("\\bdocs/([a-z0-9_/-]+\\.md),\\s*");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.+?)\\s*$");
    private static final Pattern BULLET_LEAD = Pattern.compile("^\\s*(?:[-*]|\\d+\\.)\\s+\\*\\*(.+?)\\*\\*");
    private static final Pattern COMMENT_PREFIX = Pattern.compile("^\\s*(?:\\*|//)\\s?");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]]+)]\\([^)]+\\)");

    /**
     * Every {@code docs/<file>.md, <Section>} citation in code, comments, and scenarios resolves to an existing doc
     * file and one of its headings or bold bullet leads (docs/testing.md, Structural rules).
     */
    @Test
    void eachDocSectionCitationResolves() throws IOException {
        var docSections = new java.util.concurrent.ConcurrentHashMap<String, Optional<Set<String>>>();
        var files = new ArrayList<Path>();
        var roots =
                List.of(Path.of("src/main/java"), Path.of("src/test/java"), Path.of("src/test/resources/scenarios"));
        for (var root : roots) {
            try (var paths = Files.walk(root)) {
                paths.filter(Files::isRegularFile)
                        .filter(file -> {
                            var name = file.getFileName().toString();
                            return name.endsWith(".java") || name.endsWith(".md");
                        })
                        .forEach(files::add);
            }
        }
        var violations = new TreeSet<String>();
        files.parallelStream()
                .flatMap(file -> {
                    try {
                        var raw = Files.readString(file);
                        if (!raw.contains("docs/")) {
                            return Stream.empty();
                        }
                        var unwrapped = unwrapLines(raw.lines().toList());
                        var matcher = DOC_CITATION.matcher(unwrapped);
                        var local = new ArrayList<String>();
                        while (matcher.find()) {
                            var rel = matcher.group(1);
                            var rawSection = extractSection(unwrapped, matcher.end());
                            if (rawSection.isEmpty() || rawSection.endsWith(".md")) {
                                continue;
                            }
                            var first = firstSegment(rawSection);
                            if (first.isEmpty() || first.endsWith(".md")) {
                                continue;
                            }
                            var sections = docSections.computeIfAbsent(rel, CitationsTest::loadDocSections);
                            if (sections.isEmpty()) {
                                local.add("missing file: docs/" + rel);
                                continue;
                            }
                            var key = normalizeSection(first);
                            boolean matched = sections.get().stream().anyMatch(s -> s.equals(key) || s.startsWith(key));
                            if (!matched) {
                                local.add("docs/" + rel + ", " + first);
                            }
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .forEachOrdered(violations::add);
        assertThat(violations)
                .as("unresolved docs/<file>.md, <Section> citations")
                .isEmpty();
    }

    private static String unwrapLines(List<String> lines) {
        var sb = new StringBuilder();
        for (var line : lines) {
            var trimmed = COMMENT_PREFIX.matcher(line).replaceFirst("").trim();
            if (trimmed.isEmpty()) {
                sb.append('\n');
            } else {
                if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append(' ');
                }
                sb.append(trimmed);
            }
        }
        return sb.toString();
    }

    /** Reads section text from {@code start} until an unmatched closing paren, semicolon, quote, or newline. */
    private static String extractSection(String text, int start) {
        int depth = 0;
        int i = start;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                if (depth == 0) {
                    break;
                }
                depth--;
            } else if (depth == 0 && (c == ';' || c == '\n' || c == '"' || c == '`')) {
                break;
            } else if (depth == 0 && c == '.' && i + 1 < text.length() && text.charAt(i + 1) == ' ') {
                // Keep statutory abbreviations like "s. 112(3.01)"
                boolean isAbbrev = i >= 1
                        && Character.isLetter(text.charAt(i - 1))
                        && (i < 2 || !Character.isLetter(text.charAt(i - 2)));
                if (!isAbbrev) {
                    break;
                }
            }
            i++;
        }
        return text.substring(start, i).trim();
    }

    private static String firstSegment(String rawSection) {
        int depth = 0;
        String seg = rawSection;
        for (int i = 0; i < rawSection.length(); i++) {
            char c = rawSection.charAt(i);
            if (c == '(') {
                if (depth == 0 && i > 0 && rawSection.charAt(i - 1) == ' ') {
                    seg = rawSection.substring(0, i);
                    break;
                }
                depth++;
            } else if (c == ')' && depth > 0) {
                depth--;
            } else if (depth == 0 && (c == ',' || c == ':')) {
                seg = rawSection.substring(0, i);
                break;
            }
        }
        return seg.trim().replaceAll("\\.+$", "");
    }

    private static Optional<Set<String>> loadDocSections(String rel) {
        var path = Path.of("docs", rel);
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        var sections = new HashSet<String>();
        try {
            for (var line : Files.readAllLines(path)) {
                var heading = HEADING.matcher(line);
                if (heading.matches()) {
                    sections.add(normalizeSection(stripMarkdown(heading.group(1))));
                }
                var lead = BULLET_LEAD.matcher(line);
                if (lead.find()) {
                    sections.add(normalizeSection(stripMarkdown(lead.group(1)).replaceAll("[:.]+$", "")));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return Optional.of(sections);
    }

    private static String stripMarkdown(String text) {
        return MD_LINK.matcher(text)
                .replaceAll("$1")
                .replace("`", "")
                .replace("**", "")
                .trim();
    }

    private static String normalizeSection(String text) {
        return text.replace("`", "").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Reverse {@code @FormLine} check ({@code docs/testing.md}, Structural rules): every form
     * line listed in {@code tools/citations/manifests/forms/*.json} must be annotated with {@link FormLine} in main
     * code or listed in {@code src/main/resources/scope/<area>.json}, with no pending entries remaining.
     */
    @Test
    void everyManifestFormLineIsAccountedFor() throws IOException {
        checkManifests(
                MANIFESTS.resolve("forms"),
                "form",
                "lines",
                "formLines",
                citedLines().keySet());
    }

    /**
     * Reverse {@code @Statute} check ({@code docs/testing.md}, Structural rules): every
     * subsection listed in {@code tools/citations/manifests/statutes/*.json} must be annotated with {@link Statute} in
     * main code, named by a reference file's source (a jurisdiction's rules read from its file are cited there:
     * citations.json's references, held to the law's words as the code's are), or listed in {@code
     * src/main/resources/scope/<area>.json}, with no pending entries remaining.
     */
    @Test
    void everyManifestStatuteProvisionIsAccountedFor() throws IOException {
        var named = new TreeSet<String>();
        referenced(root()).values().forEach(named::addAll);
        var cited = new TreeSet<>(citedProvisions().keySet());
        cited.addAll(named);
        checkManifests(MANIFESTS.resolve("statutes"), "act", "provisions", "provisions", cited);
        assertThat(namedByAFileAndScopedOut(named))
                .as("provisions a reference file's source names that their area's scope lists as not applied")
                .isEmpty();
    }

    /**
     * A reference file names what its rules apply: a provision its area's scope lists as left out is one or the other,
     * so naming both lets an unapplied provision pass as cited.
     */
    private static List<String> namedByAFileAndScopedOut(Set<String> named) throws IOException {
        var both = new ArrayList<String>();
        try (var files = Files.list(MANIFESTS.resolve("statutes"))) {
            for (Path file :
                    files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonNode root = Json.mapper().readTree(Files.readString(file));
                Path scopeFile = SCOPE.resolve(root.path("area").asString("") + ".json");
                if (!Files.exists(scopeFile)) {
                    continue;
                }
                Set<String> scoped = scopeEntries(scopeFile, "provisions");
                for (JsonNode entry : root.path("provisions")) {
                    String key = root.path("act").asString("") + " " + entry.asString("");
                    if (named.contains(key) && scoped.contains(key)) {
                        both.add(file.getFileName() + ": " + key);
                    }
                }
            }
        }
        return both;
    }

    private void checkManifests(
            Path dir, String sourceField, String entriesField, String scopeField, Set<String> citedKeys)
            throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        List<Path> manifests;
        try (var files = Files.list(dir)) {
            manifests =
                    files.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        var problems = new ArrayList<String>();
        var seenAcrossFiles = new HashMap<String, String>();
        for (Path file : manifests) {
            JsonNode root = Json.mapper().readTree(Files.readString(file));
            String source = root.path(sourceField).asString("");
            String area = root.path("area").asString("");
            if (source.isBlank() || area.isBlank()) {
                problems.add(file + ": missing '" + sourceField + "' or 'area'");
                continue;
            }
            Path scopeFile = SCOPE.resolve(area + ".json");
            if (!Files.exists(scopeFile)) {
                problems.add(file + ": unknown scope area '" + area + "' (" + scopeFile + " does not exist)");
                continue;
            }
            Set<String> scoped = scopeEntries(scopeFile, scopeField);
            var pending = root.path("pending");
            if (pending.size() > 0) {
                problems.add(
                        file + ": non-empty 'pending' array is no longer allowed (" + pending.size() + " entries)");
            }

            var seen = new HashSet<String>();
            for (JsonNode entryNode : root.path(entriesField)) {
                String entry = entryNode.asString("");
                if (!seen.add(entry)) {
                    problems.add(file + ": duplicate entry '" + entry + "'");
                    continue;
                }
                String key = source + " " + entry;
                if ("form".equals(sourceField)) {
                    var prior =
                            seenAcrossFiles.putIfAbsent(key, file.getFileName().toString());
                    if (prior != null) {
                        problems.add(file + ": duplicate entry '" + key + "' also listed in " + prior);
                    }
                }
                boolean covered = citedKeys.contains(key) || scoped.contains(key);
                if (!covered) {
                    problems.add(file + ": unaccounted entry '" + key + "' (not in code or scope/" + area + ".json)");
                }
            }
        }
        assertThat(problems)
                .as("reverse citation manifest violations in %s", dir)
                .isEmpty();
    }

    private static Set<String> scopeEntries(Path scopeFile, String field) throws IOException {
        var entries = new HashSet<String>();
        JsonNode root = Json.mapper().readTree(Files.readString(scopeFile));
        for (JsonNode item : root.path("entries")) {
            for (JsonNode n : item.path(field)) {
                if (n.isObject()) {
                    if ("provisions".equals(field)) {
                        entries.add(n.path("act").asString("") + " "
                                + n.path("section").asString(""));
                    } else if ("formLines".equals(field)) {
                        entries.add(n.path("form").asString("") + " "
                                + n.path("line").asString(""));
                    }
                } else {
                    entries.add(n.asString(""));
                }
            }
        }
        return entries;
    }

    /** Holds the code's citations to citations.json's; one that only a reference file names isn't stale. */
    private void check(
            Map<String, String> cited,
            Map<String, JsonNode> recorded,
            List<String> fromSource,
            Set<String> referenced) {
        assertThat(cited).as("citations found").isNotEmpty();
        var missing = cited.keySet().stream()
                .filter(key -> !recorded.containsKey(key))
                .map(key -> key + " \"" + cited.get(key) + "\"")
                .toList();
        var renamed = cited.keySet().stream()
                .filter(recorded::containsKey)
                .filter(key ->
                        !cited.get(key).equals(recorded.get(key).path("name").asString("")))
                .map(key -> key + ": the code says \"" + cited.get(key) + "\", citations.json \""
                        + recorded.get(key).path("name").asString("") + "\"")
                .toList();
        var unread = recorded.entrySet().stream()
                .flatMap(e -> fromSource.stream()
                        .filter(field -> e.getValue().path(field).asString("").isBlank())
                        .map(field -> e.getKey() + ": no " + field))
                .toList();
        var stale = recorded.keySet().stream()
                .filter(key -> !cited.containsKey(key) && !referenced.contains(key))
                .toList();
        assertThat(missing).as("cited but not in citations.json").isEmpty();
        assertThat(renamed).as("named otherwise than when its source was read").isEmpty();
        assertThat(unread).as("without the source's words").isEmpty();
        assertThat(stale).as("in citations.json but cited nowhere").isEmpty();
    }
}
