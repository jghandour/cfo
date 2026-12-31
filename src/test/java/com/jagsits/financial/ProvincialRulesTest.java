package com.jagsits.financial;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.OnForm;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.TablesUsed;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaModifier;
import java.io.IOException;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A province's rules stay its own (docs/architecture.md): shared code names none of a province's classes but its
 * config, to register it, nor the province or its forms in its comments and text, a province's form lines and statutes
 * are on its own classes only, and an amount each jurisdiction's statute defines is named by each jurisdiction's rules
 * (StatuteByJurisdiction). A province's classes are named for it: its title as an identifier ({@link #prefix}).
 */
@Tag("rules")
class ProvincialRulesTest implements WithAssertions {

    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path GUIDE = Path.of("src/main/resources/guide");
    private static final EnumMap<Province, String> PREFIXES = buildPrefixes();
    private static final List<TermCheck> PROVINCE_NAMES = provinceNameChecks();
    private static final List<TermCheck> PROVINCIAL_TERMS = provincialTerms();

    private record TermCheck(String label, String needle, boolean ignoreCase, Pattern pattern) {
        boolean matches(String content) {
            boolean mayMatch = ignoreCase ? Strings.CI.contains(content, needle) : content.contains(needle);
            return mayMatch && pattern.matcher(content).find();
        }
    }

    private static final Pattern PROVINCE_CONFIG = Pattern.compile(Arrays.stream(Province.values())
            .map(ProvincialRulesTest::prefix)
            .collect(joining("|", "\\b(", ")\\w*BeanConfig\\b")));
    private static final String PROVINCE_CODES = Arrays.stream(Province.values())
            .map(p -> StringUtils.lowerCase(p.name()))
            .collect(joining("|"));
    private static final Pattern PROVINCE_FILE = Pattern.compile(
            "(?:[/-](" + PROVINCE_CODES + ")(?:\\.json\\b|/|-)|\\b(" + PROVINCE_CODES + ")-[a-z0-9-]+\\.json\\b)");

    /** The start of a JSON subtype's name element, as far as the line shows. */
    private static final Pattern SUBTYPE_NAME = Pattern.compile("@(JsonSubTypes\\.)?Type\\([^)]*\\bname\\s*=\\s*$");

    /**
     * A province's code as a word ("ON"), read in comments and string literals only: in code it's the constant the other
     * checks see.
     */
    private static final Pattern PROVINCE_CODE =
            Pattern.compile(Arrays.stream(Province.values()).map(Province::name).collect(joining("|", "\\b(", ")\\b")));

    @Test
    void sharedCodeNamesNoProvincesClasses() {
        var found = ImportedClasses.main().stream()
                .filter(c -> province(c).isEmpty())
                .flatMap(c -> c.getDirectDependenciesFromSelf().stream())
                .filter(d -> province(d.getTargetClass()).isPresent()
                        && !(topLevel(d.getTargetClass()).endsWith("BeanConfig")
                                && d.getOriginClass().getPackageName().equals(RuleScopes.APP)
                                && topLevel(d.getOriginClass()).equals("ProvincesBeanConfig")))
                .map(Dependency::getDescription)
                .distinct()
                .toList();
        assertThat(found).isEmpty();
    }

    /**
     * A province's constant (Province.ON, LockedInJurisdiction.ON, Subdivision.CA_ON) is named only by the province's
     * own classes and by the declaration of the enum of jurisdictions it's one of, never by its methods: shared code
     * that picks one wires a province's rules in.
     */
    @Test
    void sharedCodeNamesNoProvincesConstant() {
        var constants = Arrays.stream(Province.values()).map(Province::name).collect(toSet());
        var subdivisionConstants = Arrays.stream(Province.values())
                .map(p -> p.getSubdivision().name())
                .collect(toSet());
        var found = ImportedClasses.main().stream()
                .filter(c -> province(c).isEmpty())
                .flatMap(c -> c.getFieldAccessesFromSelf().stream())
                .filter(access -> !declares(access)
                        && ((constants.contains(access.getTarget().getName())
                                        && (access.getTargetOwner().isEquivalentTo(Province.class)
                                                || isJurisdictions(access.getTargetOwner())))
                                || (subdivisionConstants.contains(
                                                access.getTarget().getName())
                                        && access.getTargetOwner().isEquivalentTo(Subdivision.class))))
                .map(access -> access.getOrigin().getFullName() + ": "
                        + access.getTargetOwner().getSimpleName() + "."
                        + access.getTarget().getName())
                .distinct()
                .toList();
        assertThat(found).isEmpty();
    }

    /**
     * An enum of jurisdictions declaring its constants (with the province each is for: a Form's, an Act's, Province's,
     * Subdivision's): its static initializer and the values() it compiles.
     */
    private static boolean declares(JavaFieldAccess access) {
        var origin = access.getOrigin();
        return (isJurisdictions(origin.getOwner())
                        || origin.getOwner().isEquivalentTo(Province.class)
                        || origin.getOwner().isEquivalentTo(Subdivision.class))
                && (origin.getName().equals("<clinit>") || origin.getName().equals("$values"));
    }

    /**
     * Each enum of jurisdictions that gives a province's own ({@code of(Province)}) has one for every province, its
     * constant named for it.
     */
    @Test
    void jurisdictionsGiveEveryProvince() throws ReflectiveOperationException {
        var found = new ArrayList<String>();
        for (var type : ImportedClasses.main()) {
            if (!isJurisdictions(type)) {
                continue;
            }
            var of = type.reflect().getMethods();
            for (var method : of) {
                if (method.getName().equals("of")
                        && Modifier.isStatic(method.getModifiers())
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0] == Province.class) {
                    for (var province : Province.values()) {
                        try {
                            method.invoke(null, province);
                        } catch (java.lang.reflect.InvocationTargetException e) {
                            found.add(type.getSimpleName() + ": " + province + ", " + e.getCause());
                        }
                    }
                }
            }
        }
        assertThat(found).isEmpty();
    }

    /**
     * What answers for a province ({@code Province province()}, the strategies a ByProvince holds) is the province's.
     */
    @Test
    void provincesStrategiesAreNamedForTheirProvince() {
        var found = ImportedClasses.main().stream()
                .filter(c -> c.getMethods().stream()
                        .anyMatch(m -> m.getName().equals("province")
                                && m.getParameters().isEmpty()
                                && m.getRawReturnType().isEquivalentTo(Province.class)))
                .flatMap(strategy -> strategy.getAllSubclasses().stream())
                .filter(c -> !c.isInterface()
                        && !c.getModifiers().contains(JavaModifier.ABSTRACT)
                        && province(c).isEmpty())
                .map(JavaClass::getName)
                .toList();
        assertThat(found).isEmpty();
    }

    /**
     * Javadoc, comments and text are not in the bytecode, so read from the sources: shared code describes a province's
     * rules only as any province's, and names a province only by its config: not by its name, its code in its comments or
     * strings, its forms, or its reference files. The enums of jurisdictions (a province's constant beside the others:
     * Form, Act, Province) name them.
     */
    @Test
    void sharedCodeNamesNoProvinceInItsText() {
        var sharedTypes = ImportedClasses.main().stream()
                .filter(type -> !type.isNestedClass()
                        && !type.isAnonymousClass()
                        && province(type).isEmpty()
                        && !isJurisdictions(type))
                .toList();
        var found = sharedTypes.parallelStream()
                .flatMap(type -> {
                    var source = SOURCES.resolve(type.getName().replace('.', '/') + ".java");
                    if (!Files.exists(source)) {
                        return Stream.empty();
                    }
                    try {
                        var lines = Files.readAllLines(source);
                        var text = textOf(lines, ownConstants(type.reflect()));
                        var local = new ArrayList<String>();
                        String rel = null;
                        for (int i = 0; i < lines.size(); i++) {
                            var raw = lines.get(i);
                            var line = raw.contains("BeanConfig")
                                    ? PROVINCE_CONFIG.matcher(raw).replaceAll("")
                                    : raw;
                            for (int j = 0; j < PROVINCE_NAMES.size(); j++) {
                                var check = PROVINCE_NAMES.get(j);
                                if (check.matches(line)) {
                                    if (rel == null) {
                                        rel = SOURCES.relativize(source).toString();
                                    }
                                    local.add(rel + ":" + (i + 1) + ": " + check.label());
                                }
                            }
                            var textLine = text.get(i);
                            if (!textLine.isBlank()) {
                                var code = PROVINCE_CODE.matcher(textLine);
                                while (code.find()) {
                                    if (rel == null) {
                                        rel = SOURCES.relativize(source).toString();
                                    }
                                    local.add(rel + ":" + (i + 1) + ": " + code.group());
                                }
                            }
                            if (line.indexOf('.') >= 0 || line.indexOf('/') >= 0 || line.indexOf('-') >= 0) {
                                var file = PROVINCE_FILE.matcher(line);
                                while (file.find()) {
                                    if (rel == null) {
                                        rel = SOURCES.relativize(source).toString();
                                    }
                                    local.add(rel + ":" + (i + 1) + ": " + file.group());
                                }
                            }
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .sorted()
                .toList();
        assertThat(found).isEmpty();
    }

    /**
     * Provincial statute abbreviations (each non-federal {@link Act}'s title plus common abbreviations) and provincial
     * programme names stay out of shared Java (code, comments, messages, OpenAPI/MCP descriptions) and shared guide
     * files (docs/testing.md, Structural rules).
     */
    @Test
    void sharedCodeAndGuidesNameNoProvincialTerms() throws IOException {
        var sharedTypes = ImportedClasses.main().stream()
                .filter(type -> !type.isNestedClass()
                        && !type.isAnonymousClass()
                        && province(type).isEmpty()
                        && !isJurisdictions(type))
                .toList();
        var violations = new TreeSet<String>();
        sharedTypes.parallelStream()
                .flatMap(type -> {
                    var source = SOURCES.resolve(type.getName().replace('.', '/') + ".java");
                    if (!Files.exists(source)) {
                        return Stream.empty();
                    }
                    try {
                        var content = collapseLines(Files.readString(source));
                        var rel = SOURCES.relativize(source).toString().replace('\\', '/');
                        var local = new ArrayList<String>();
                        for (var term : PROVINCIAL_TERMS) {
                            if (term.matches(content)) {
                                local.add(rel + ": " + term.label());
                            }
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .forEachOrdered(violations::add);
        List<Path> guides;
        try (var paths = Files.walk(GUIDE)) {
            guides = paths.filter(p -> p.toString().endsWith(".md")).sorted().toList();
        }
        guides.parallelStream()
                .flatMap(file -> {
                    try {
                        var content = collapseLines(Files.readString(file));
                        var rel = "guide/" + GUIDE.relativize(file).toString().replace('\\', '/');
                        var local = new ArrayList<String>();
                        for (var term : PROVINCIAL_TERMS) {
                            if (term.matches(content)) {
                                local.add(rel + ": " + term.label());
                            }
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .forEachOrdered(violations::add);
        assertThat(violations)
                .as("shared code and guide files naming provincial statute abbreviations or programme names")
                .isEmpty();
    }

    /** Collapses newlines, Javadoc {@code *} and {@code //} continuation prefixes, and whitespace into single spaces. */
    private static String collapseLines(String content) {
        return content.replaceAll("(?:\\r?\\n\\s*(?:\\*(?!/)|//)\\s*|\\s+)", " ");
    }

    /** Registry of provincial statute titles/abbreviations and provincial programme names. */
    private static List<TermCheck> provincialTerms() {
        var terms = new ArrayList<TermCheck>();
        for (var act : Act.values()) {
            if (act.getJurisdiction() == Jurisdiction.FEDERAL) {
                continue;
            }
            var title = act.getTitle();
            if (!title.isBlank()) {
                // Not where it ends a federal act's longer name, its title or its constant's words (the Employment
                // Insurance Act isn't the Insurance Act).
                var withinFederal = Arrays.stream(Act.values())
                        .filter(federal -> federal.getJurisdiction() == Jurisdiction.FEDERAL)
                        .flatMap(federal -> Stream.of(
                                federal.getTitle(),
                                Arrays.stream(federal.name().split("_"))
                                        .map(word -> word.charAt(0)
                                                + word.substring(1).toLowerCase(Locale.ROOT))
                                        .collect(Collectors.joining(" "))))
                        .filter(federal -> federal.length() > title.length() && federal.endsWith(title))
                        .map(federal ->
                                "(?<!" + Pattern.quote(federal.substring(0, federal.length() - title.length())) + ")")
                        .collect(Collectors.joining());
                terms.add(new TermCheck(
                        title,
                        title,
                        true,
                        Pattern.compile(
                                "(?<![\\p{Alnum}_])" + withinFederal + Pattern.quote(title) + "(?![\\p{Alnum}_])",
                                Pattern.CASE_INSENSITIVE)));
            }
        }
        terms.add(new TermCheck("TA 2007", "2007", false, Pattern.compile("\\bTA\\s+2007\\b")));
        terms.add(new TermCheck("EATA", "EATA", false, Pattern.compile("\\bEATA\\b")));
        terms.add(new TermCheck("LIFT", "LIFT", false, Pattern.compile("\\bLIFT\\b")));
        terms.add(new TermCheck(
                "health premium",
                "health premium",
                true,
                Pattern.compile("\\bhealth premium\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("GAINS", "GAINS", false, Pattern.compile("\\bGAINS\\b")));
        terms.add(new TermCheck("EHT", "EHT", false, Pattern.compile("\\bEHT\\b")));
        terms.add(new TermCheck("OEPTC", "OEPTC", false, Pattern.compile("\\bOEPTC\\b")));
        terms.add(new TermCheck("OSTC", "OSTC", false, Pattern.compile("\\bOSTC\\b")));
        terms.add(new TermCheck("OCB", "OCB", false, Pattern.compile("\\bOCB\\b")));
        terms.add(new TermCheck("OHP", "OHP", false, Pattern.compile("\\bOHP\\b")));
        terms.add(new TermCheck("OTB", "OTB", false, Pattern.compile("\\bOTB\\b")));
        terms.add(new TermCheck("ON428", "ON428", false, Pattern.compile("\\bON428\\b")));
        terms.add(new TermCheck("ON479", "ON479", true, Pattern.compile("\\bON479\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("T3ON", "T3ON", false, Pattern.compile("\\bT3ON\\b")));
        terms.add(new TermCheck("OBCA", "OBCA", false, Pattern.compile("\\bOBCA\\b")));
        terms.add(new TermCheck("SLRA", "SLRA", false, Pattern.compile("\\bSLRA\\b")));
        terms.add(new TermCheck("LTT", "LTT", false, Pattern.compile("\\bLTT\\b")));
        terms.add(new TermCheck("NOEC", "NOEC", false, Pattern.compile("\\bNOEC\\b")));
        terms.add(new TermCheck("ON-BEN", "ON-BEN", true, Pattern.compile("\\bON-BEN\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("TD1ON", "TD1ON", true, Pattern.compile("\\bTD1ON\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck(
                "T2SCH500", "T2SCH500", true, Pattern.compile("\\bT2SCH500\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck(
                "Schedule 500", "500", true, Pattern.compile("\\bSchedule\\s+500\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck(
                "Schedule 504", "504", true, Pattern.compile("\\bSchedule\\s+504\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck(
                "Schedule 508", "508", true, Pattern.compile("\\bSchedule\\s+508\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("ON(S2)", "ON(S2)", true, Pattern.compile("ON\\(S2\\)", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("ON(S11)", "ON(S11)", true, Pattern.compile("ON\\(S11\\)", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("9955E", "9955E", true, Pattern.compile("\\b9955E\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("2272E", "2272E", true, Pattern.compile("\\b2272E\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("2262E", "2262E", true, Pattern.compile("\\b2262E\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck(
                "Trillium", "Trillium", true, Pattern.compile("\\bTrillium\\b", Pattern.CASE_INSENSITIVE)));
        terms.add(new TermCheck("5006-", "5006-", false, Pattern.compile("\\b5006-")));
        return List.copyOf(terms);
    }

    @Test
    void textIsCommentsAndStringsWhereverTheyAre() {
        var text = textOf(
                List.of(
                        "int x = 1; // after ON",
                        "/* opens",
                        "   inner ON line",
                        "*/ var y = ON;",
                        "throw new IllegalArgumentException(\"in ON\" + c + '\\'');",
                        "var s = \"\"\"",
                        "    block ON",
                        "    \"\"\"; var z = ON;",
                        "@JsonSubTypes.Type(name = \"ON\")",
                        "var m = \"a\\nON\";",
                        "var p = Province.valueOf(\"ON\");",
                        "var q = \"a // b\" + ON;",
                        "var r = \"/*\"; var q = ON;",
                        "ON",
                        "var d = '\"' + ON + \"x\";",
                        "var e = \"a\\\"ON\\\"b\";",
                        "/* ON */ code ON"),
                Set.of("ON"));
        assertThat(text)
                .map(t -> PROVINCE_CODE.matcher(t).results().count())
                .containsExactly(1L, 0L, 1L, 0L, 1L, 0L, 1L, 0L, 0L, 1L, 1L, 0L, 0L, 0L, 0L, 1L, 1L);
    }

    @Test
    void provincesFormsAndStatutesAreOnTheirOwnClasses() {
        var found = new TreeSet<String>();
        ImportedClasses.main().stream()
                .map(JavaClass::reflect)
                .forEach(type -> Stream.<AnnotatedElement>concat(
                                Arrays.stream(type.getDeclaredFields()), Arrays.stream(type.getDeclaredMethods()))
                        .forEach(element -> {
                            var member = (Member) element;
                            for (var jurisdiction : jurisdictions(element)) {
                                if (jurisdiction == Jurisdiction.FEDERAL) {
                                    continue;
                                }
                                boolean own = jurisdiction
                                                .findProvince()
                                                .map(ProvincialRulesTest::prefix)
                                                .filter(nestedName(type)::startsWith)
                                                .isPresent()
                                        || (element instanceof Field field
                                                && field.isEnumConstant()
                                                && field.getName().equals(jurisdiction.name()));
                                if (!own) {
                                    found.add(nestedName(type) + "." + member.getName() + ": " + jurisdiction);
                                }
                            }
                        }));
        assertThat(found).isEmpty();
    }

    /**
     * An amount each jurisdiction's statute defines: every jurisdiction's rules name theirs.
     */
    @Test
    void eachJurisdictionNamesItsStatute() {
        var missing = new TreeSet<String>();
        var marked = new ArrayList<String>();
        ImportedClasses.main().stream()
                .map(JavaClass::reflect)
                .forEach(type -> Stream.<AnnotatedElement>concat(
                                Arrays.stream(type.getDeclaredFields()), Arrays.stream(type.getDeclaredMethods()))
                        .forEach(element -> {
                            var byJurisdiction = element.getAnnotation(StatuteByJurisdiction.class);
                            if (byJurisdiction == null) {
                                return;
                            }
                            marked.add(nestedName(type) + "." + ((Member) element).getName());
                            var by = byJurisdiction.by();
                            if (by.isEnum()) {
                                Arrays.stream(by.getFields())
                                        .filter(Field::isEnumConstant)
                                        .filter(constant -> constant.getAnnotationsByType(Statute.class).length == 0)
                                        .forEach(
                                                constant -> missing.add(by.getSimpleName() + "." + constant.getName()));
                                return;
                            }
                            var implementations = ImportedClasses.main().get(by).getAllSubclasses().stream()
                                    .map(JavaClass::reflect)
                                    .filter(c -> !c.isInterface() && !Modifier.isAbstract(c.getModifiers()))
                                    .toList();
                            if (implementations.isEmpty()) {
                                missing.add(by.getSimpleName() + ": no implementation");
                            }
                            implementations.forEach(implementation -> {
                                var implProvince =
                                        province(ImportedClasses.main().get(implementation));
                                var methods = Arrays.stream(implementation.getDeclaredMethods())
                                        .filter(m -> m.getName().equals(byJurisdiction.method())
                                                && m.getAnnotationsByType(Statute.class).length > 0)
                                        .toList();
                                if (methods.isEmpty()) {
                                    missing.add(implementation.getSimpleName() + "." + byJurisdiction.method());
                                } else if (implProvince.isPresent()) {
                                    for (var method : methods) {
                                        for (var statute : method.getAnnotationsByType(Statute.class)) {
                                            var j = statute.act().getJurisdiction();
                                            if (j != Jurisdiction.FEDERAL
                                                    && j.findProvince()
                                                            .filter(implProvince.get()::equals)
                                                            .isEmpty()) {
                                                missing.add(implementation.getSimpleName() + "." + method.getName()
                                                        + ": statute jurisdiction " + j + " != " + implProvince.get());
                                            }
                                        }
                                    }
                                }
                            });
                        }));
        assertThat(marked).as("amounts each jurisdiction's statute defines").isNotEmpty();
        assertThat(missing).isEmpty();
    }

    /**
     * A line each jurisdiction's form has: every jurisdiction's rules name theirs, at the precision the shared amount
     * gives (which a request's amount is read at).
     */
    @Test
    void eachJurisdictionNamesItsFormLine() {
        var missing = new TreeSet<String>();
        var disagreeing = new TreeSet<String>();
        var marked = new ArrayList<String>();
        ImportedClasses.main().stream()
                .map(JavaClass::reflect)
                .forEach(type -> Stream.<AnnotatedElement>concat(
                                Arrays.stream(type.getDeclaredFields()), Arrays.stream(type.getDeclaredMethods()))
                        .forEach(element -> {
                            var byJurisdiction = element.getAnnotation(FormLineByJurisdiction.class);
                            if (byJurisdiction == null) {
                                return;
                            }
                            marked.add(nestedName(type) + "." + ((Member) element).getName());
                            var implementations =
                                    ImportedClasses.main().get(byJurisdiction.by()).getAllSubclasses().stream()
                                            .map(JavaClass::reflect)
                                            .filter(c -> !c.isInterface() && !Modifier.isAbstract(c.getModifiers()))
                                            .toList();
                            if (implementations.isEmpty()) {
                                missing.add(byJurisdiction.by().getSimpleName() + ": no implementation");
                            }
                            implementations.forEach(implementation -> {
                                var implProvince =
                                        province(ImportedClasses.main().get(implementation));
                                var lines = Arrays.stream(implementation.getDeclaredMethods())
                                        .filter(m -> m.getName().equals(byJurisdiction.method()))
                                        .flatMap(m -> Arrays.stream(m.getAnnotationsByType(FormLine.class)))
                                        .toList();
                                if (lines.isEmpty()) {
                                    missing.add(implementation.getSimpleName() + "." + byJurisdiction.method());
                                }
                                lines.stream()
                                        .filter(line -> line.precision() != byJurisdiction.precision())
                                        .forEach(line -> disagreeing.add(implementation.getSimpleName() + "."
                                                + byJurisdiction.method() + ": " + line.precision() + ", not "
                                                + byJurisdiction.precision()));
                                if (implProvince.isPresent()) {
                                    for (var line : lines) {
                                        var j = line.form().getJurisdiction();
                                        if (j != Jurisdiction.FEDERAL
                                                && j.findProvince()
                                                        .filter(implProvince.get()::equals)
                                                        .isEmpty()) {
                                            disagreeing.add(implementation.getSimpleName() + "."
                                                    + byJurisdiction.method() + ": form jurisdiction " + j + " != "
                                                    + implProvince.get());
                                        }
                                    }
                                }
                            });
                        }));
        assertThat(marked).as("amounts each jurisdiction's form has a line for").isNotEmpty();
        assertThat(missing).isEmpty();
        assertThat(disagreeing)
                .as("lines at another precision or jurisdiction than the one they share")
                .isEmpty();
    }

    /**
     * Every {@link ByProvince} strategy interface held by a calculator or its helper delegates exposes a
     * {@code tablesUsed(...)} method returning {@link TablesUsed} so adding a table-backed province never requires
     * editing shared calculator code.
     */
    @Test
    void calculatorProvincialStrategiesExposeTablesUsed() {
        var missing = new TreeSet<String>();
        var checked = new TreeSet<String>();
        for (var jc : ImportedClasses.main()) {
            String pkg = jc.getPackageName();
            if (pkg.startsWith("com.jagsits.financial.common")
                    || pkg.startsWith("com.jagsits.financial.planning")
                    || pkg.startsWith("com.jagsits.financial.app")) {
                continue;
            }
            Class<?> type = jc.reflect();
            if (type.isInterface()) {
                continue;
            }
            for (var field : type.getDeclaredFields()) {
                if (field.getType() != ByProvince.class) {
                    continue;
                }
                if (!(field.getGenericType() instanceof ParameterizedType pt)) {
                    continue;
                }
                var arg = pt.getActualTypeArguments()[0];
                if (!(arg instanceof Class<?> strategy) || !strategy.isInterface()) {
                    continue;
                }
                checked.add(strategy.getSimpleName());
                boolean hasTablesUsed = Arrays.stream(strategy.getMethods())
                        .anyMatch(m -> m.getName().equals("tablesUsed") && m.getReturnType() == TablesUsed.class);
                if (!hasTablesUsed) {
                    missing.add(strategy.getName());
                }
            }
        }
        assertThat(checked).as("calculator ByProvince strategy interfaces").isNotEmpty();
        assertThat(missing)
                .as("calculator ByProvince strategy interfaces missing tablesUsed(...)")
                .isEmpty();
    }

    private static List<Jurisdiction> jurisdictions(AnnotatedElement element) {
        var all = new ArrayList<Jurisdiction>();
        Arrays.stream(element.getAnnotationsByType(FormLine.class))
                .forEach(l -> all.add(l.form().getJurisdiction()));
        Arrays.stream(element.getAnnotationsByType(Statute.class))
                .forEach(s -> all.add(s.act().getJurisdiction()));
        Optional.ofNullable(element.getAnnotation(OnForm.class))
                .ifPresent(f -> all.add(f.value().getJurisdiction()));
        return all;
    }

    private static final Province[] PROVINCES = Province.values();

    private static Optional<Province> province(JavaClass type) {
        String top = topLevel(type);
        for (int i = 0; i < PROVINCES.length; i++) {
            var p = PROVINCES[i];
            if (top.startsWith(prefix(p))) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    private static EnumMap<Province, String> buildPrefixes() {
        var map = new EnumMap<Province, String>(Province.class);
        for (var p : Province.values()) {
            map.put(
                    p,
                    Arrays.stream(p.getTitle().split("[^\\p{L}]+"))
                            .map(StringUtils::capitalize)
                            .collect(joining()));
        }
        return map;
    }

    static String prefix(Province province) {
        return Objects.requireNonNull(PREFIXES.get(province));
    }

    /**
     * Each line's comments and string literals (text blocks too), the code between them blanked: a comment after code,
     * a block comment's every line, a message or a description. A literal that is a JSON subtype's name
     * ({@code @JsonSubTypes.Type(name = "ON")}) and one of the file's own enum constants (Closing's "ON") is the
     * constant's name, not text.
     */
    private static List<String> textOf(List<String> lines, Set<String> ownConstants) {
        var text = new ArrayList<String>(lines.size());
        var state = Lexed.CODE;
        var kept = new StringBuilder();
        for (var line : lines) {
            kept.setLength(0);
            int len = line.length();
            int i = 0;
            while (i < len) {
                switch (state) {
                    case BLOCK_COMMENT -> {
                        if (line.startsWith("*/", i)) {
                            kept.append(' ');
                            i += 2;
                            state = Lexed.CODE;
                        } else {
                            kept.append(line.charAt(i++));
                        }
                    }
                    case TEXT_BLOCK -> {
                        if (line.charAt(i) == '\\') {
                            kept.append(' ');
                            i += 2;
                        } else if (line.startsWith("\"\"\"", i)) {
                            kept.append(' ');
                            i += 3;
                            state = Lexed.CODE;
                        } else {
                            kept.append(line.charAt(i++));
                        }
                    }
                    case CODE -> {
                        char c = line.charAt(i);
                        if (c == '/' && i + 1 < len) {
                            char next = line.charAt(i + 1);
                            if (next == '/') {
                                kept.append(' ').append(line, i, len);
                                i = len;
                                break;
                            }
                            if (next == '*') {
                                kept.append(' ');
                                i += 2;
                                state = Lexed.BLOCK_COMMENT;
                                break;
                            }
                        }
                        if (c == '"' && line.startsWith("\"\"\"", i)) {
                            kept.append(' ');
                            i += 3;
                            state = Lexed.TEXT_BLOCK;
                            break;
                        }
                        if (c != '"' && c != '\'') {
                            kept.append(' ');
                            i++;
                            break;
                        }
                        int end = i + 1;
                        while (end < len && line.charAt(end) != c) {
                            end += line.charAt(end) == '\\' ? 2 : 1;
                        }
                        // An escape is blanked as a text block's is, so "\nON" keeps its word boundary.
                        var rawLiteral = line.substring(i + 1, Math.min(end, len));
                        var literal = rawLiteral.indexOf('\\') >= 0 ? rawLiteral.replaceAll("\\\\.", " ") : rawLiteral;
                        var isOwnSubtypeName = !ownConstants.isEmpty()
                                && ownConstants.contains(literal)
                                && SUBTYPE_NAME.matcher(line.substring(0, i)).find();
                        kept.append(' ').append(isOwnSubtypeName ? "" : literal).append(' ');
                        i = end + 1;
                    }
                }
            }
            text.add(kept.toString());
        }
        return text;
    }

    /** The constants of the enums declared in the type, at any depth. */
    private static Set<String> ownConstants(Class<?> type) {
        var names = new HashSet<String>();
        if (type.isEnum()) {
            Arrays.stream(type.getEnumConstants())
                    .map(c -> ((Enum<?>) c).name())
                    .forEach(names::add);
        }
        Arrays.stream(type.getDeclaredClasses())
                .map(ProvincialRulesTest::ownConstants)
                .forEach(names::addAll);
        return names;
    }

    private enum Lexed {
        CODE,
        BLOCK_COMMENT,
        TEXT_BLOCK
    }

    private static List<TermCheck> provinceNameChecks() {
        var checks = new ArrayList<TermCheck>();
        var seen = new LinkedHashSet<String>();
        // Province titles match case-insensitively without identifier boundaries so camelCase names like
        // ontarioTax or getOntarioClaim are caught too.
        for (var p : Province.values()) {
            var title = p.getTitle();
            if (seen.add(title)) {
                checks.add(new TermCheck(
                        title, title, true, Pattern.compile(Pattern.quote(title), Pattern.CASE_INSENSITIVE)));
            }
        }
        var bounded = new LinkedHashSet<String>();
        Arrays.stream(Form.values())
                .filter(f -> f.getJurisdiction() != Jurisdiction.FEDERAL)
                .forEach(f -> bounded.add(f.name().replace('_', ' ')));
        Arrays.stream(Act.values())
                .filter(a -> a.getJurisdiction() != Jurisdiction.FEDERAL)
                .forEach(a -> bounded.add(actTitle(a)));
        bounded.addAll(List.of("ON479", "9955E", "2272E", "2262E", "Trillium"));
        for (var name : bounded) {
            if (seen.add(name)) {
                checks.add(new TermCheck(
                        name,
                        name,
                        true,
                        Pattern.compile(
                                "(?<![\\p{Alnum}_])" + Pattern.quote(name) + "(?![\\p{Alnum}_])",
                                Pattern.CASE_INSENSITIVE)));
            }
        }
        // Prefix and parenthesized form codes have non-word characters at their right edge.
        checks.add(new TermCheck("ON(S2)", "ON(S2)", true, Pattern.compile("ON\\(S2\\)", Pattern.CASE_INSENSITIVE)));
        checks.add(new TermCheck("ON(S11)", "ON(S11)", true, Pattern.compile("ON\\(S11\\)", Pattern.CASE_INSENSITIVE)));
        checks.add(new TermCheck("5006-", "5006-", false, Pattern.compile("\\b5006-")));
        return List.copyOf(checks);
    }

    /** The act as its title reads: the constant's words, less its province's (ONTARIO_TAXATION_ACT: Taxation Act). */
    private static String actTitle(Act act) {
        var province = StringUtils.lowerCase(
                prefix(act.getJurisdiction().findProvince().orElseThrow()));
        return Arrays.stream(act.name().split("_"))
                .filter(word -> !word.equalsIgnoreCase(province))
                .map(word -> StringUtils.capitalize(StringUtils.lowerCase(word)))
                .collect(joining(" "));
    }

    /**
     * An enum with a constant for each jurisdiction (or each one's document): it answers with or for a province.
     */
    private static boolean isJurisdictions(JavaClass type) {
        return type.isEnum()
                && type.getMethods().stream()
                        .anyMatch(m -> m.getRawReturnType().isEquivalentTo(Jurisdiction.class)
                                || m.getRawReturnType().isEquivalentTo(Province.class)
                                || m.getRawParameterTypes().stream().anyMatch(p -> p.isEquivalentTo(Province.class)));
    }

    private static String topLevel(JavaClass type) {
        var name = type.getBaseComponentType().getName();
        var simple = name.substring(name.lastIndexOf('.') + 1);
        return simple.contains("$") ? simple.substring(0, simple.indexOf('$')) : simple;
    }

    private static String nestedName(Class<?> type) {
        return type.getName().substring(type.getPackageName().length() + 1);
    }
}
