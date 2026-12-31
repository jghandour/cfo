package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.APP;
import static com.jagsits.financial.RuleScopes.CALCULATOR_AREAS;
import static com.jagsits.financial.RuleScopes.SPECIFICATION;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.accounting.compliance.ComplianceCalculator;
import com.jagsits.financial.accounting.gifi.GifiCalculator;
import com.jagsits.financial.accounting.reconcile.ReconcileCalculator;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.common.specification.CollectsDifferences;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.corporate.tax.PassiveIncomePlanner;
import com.jagsits.financial.payroll.PayPeriodCalculator;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.personal.attribution.CorporateAttributionCalculator;
import com.jagsits.financial.realty.LandTransferTaxCalculator;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The rules over the calculators' reference models and tests (docs/testing.md, A calculator, complete):
 * one 20,000-case comparison per calculator, exact comparisons with no tolerances or leftover switches,
 * published examples and Scope pointers present.
 */
@Tag("rules")
class SpecificationRulesTest {

    private static final Set<String> ALLOWED_SYSTEM_PROPERTIES = Set.of(
            "specification.survey",
            "specification.survey.seeds",
            "specification.survey.show",
            "specification.survey.paths",
            "specification.show",
            "specification.replay",
            "specification.try",
            "specification.cases",
            "specification.seed",
            "specification.year");

    private static final Pattern SYSTEM_PROPERTY = Pattern.compile("System\\.getProperty\\(\\s*\"([^\"]+)\"");

    /** Calculators whose secondary or internal interfaces share their package's specification and examples. */
    private static final Set<Class<?>> SECONDARY_CALCULATORS =
            Set.of(PayPeriodCalculator.class, PayrollDeductionCalculator.class, PassiveIncomePlanner.class);

    /** Calculators for which CRA / Finance publish no worked numerical examples (docs/model/README.md). */
    private static final Set<Class<?>> NO_PUBLISHED_EXAMPLES = Set.of(
            CapitalPropertyCalculator.class,
            CorporateAttributionCalculator.class,
            LandTransferTaxCalculator.class,
            ReconcileCalculator.class,
            ComplianceCalculator.class,
            GifiCalculator.class);

    private static final Path COVERAGE_VERIFIED = Path.of("src/test/resources/specification/coverage-verified.txt");
    private static final Path COVERAGE_GATES = Path.of("src/test/resources/specification/coverage-gates.json");

    /**
     * docs/testing.md, A calculator, complete, (13): only the calculator's one comparison runs at the long run's
     * 20,000 cases (the build's tries); every other property declares {@code tries = Tries.NORMAL}.
     */
    private static final ArchRule ONE_LONG_RUNNING_PROPERTY_PER_COMPARISON = classes()
            .that(resideInAPackage(SPECIFICATION))
            .should(
                    new ArchCondition<>(
                            "have at most one default-tries @Property in a *ComparisonTest, and none elsewhere") {
                        @Override
                        public void check(JavaClass item, ConditionEvents events) {
                            List<JavaMethod> defaultTries = item.getMethods().stream()
                                    .filter(m -> m.isAnnotatedWith(Property.class))
                                    .filter(m -> m.getAnnotationOfType(Property.class)
                                                    .tries()
                                            == Property.TRIES_NOT_SET)
                                    .toList();
                            if (defaultTries.isEmpty()) {
                                return;
                            }
                            if (!item.getSimpleName().endsWith("ComparisonTest")) {
                                for (JavaMethod method : defaultTries) {
                                    events.add(
                                            SimpleConditionEvent.violated(
                                                    method,
                                                    method.getFullName()
                                                            + " has @Property without tries = Tries.NORMAL outside a *ComparisonTest"));
                                }
                            } else if (defaultTries.size() > 1) {
                                events.add(SimpleConditionEvent.violated(
                                        item,
                                        item.getName() + " has " + defaultTries.size()
                                                + " @Property methods without explicit tries (must be at most 1): "
                                                + defaultTries.stream()
                                                        .map(JavaMethod::getName)
                                                        .toList()));
                            }
                        }
                    });

    /**
     * docs/testing.md, Reference models: the comparison: a {@code *ComparisonTest}'s comparison (its default-tries
     * property) collects every difference ({@link CollectsDifferences}).
     */
    private static final ArchRule COMPARISONS_COLLECT_EVERY_DIFFERENCE = methods()
            .that()
            .areDeclaredInClassesThat()
            .resideInAPackage(SPECIFICATION)
            .and()
            .areAnnotatedWith(Property.class)
            .should(new ArchCondition<>("collect every difference where they are a comparison") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    Property property = method.getAnnotationOfType(Property.class);
                    if (method.getOwner().getSimpleName().endsWith("ComparisonTest")
                            && property.tries() == Property.TRIES_NOT_SET
                            && !method.isAnnotatedWith(CollectsDifferences.class)) {
                        events.add(SimpleConditionEvent.violated(
                                method,
                                method.getFullName() + " is its class's comparison without @CollectsDifferences"));
                    }
                }
            });

    /**
     * docs/testing.md, A calculator, complete, (11): a model comparison compares every figure for equality, with no
     * numeric tolerance ({@code isCloseTo} / {@code within}).
     */
    private static final ArchRule NO_TOLERANCES_IN_MODEL_COMPARISONS = noClasses()
            .that(resideInAPackage(SPECIFICATION))
            .and()
            .haveSimpleNameEndingWith("ComparisonTest")
            .should()
            .callMethodWhere(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "AssertJ isCloseTo or within",
                    call -> call.getTargetOwner().getPackageName().startsWith("org.assertj.core.api")
                            && (call.getName().equals("isCloseTo")
                                    || call.getName().equals("within"))));

    @Test
    void oneLongRunningPropertyPerComparison() {
        ONE_LONG_RUNNING_PROPERTY_PER_COMPARISON.check(ImportedClasses.tests());
    }

    @Test
    void comparisonsCollectEveryDifference() {
        COMPARISONS_COLLECT_EVERY_DIFFERENCE.check(ImportedClasses.tests());
    }

    @Test
    void noTolerancesInModelComparisons() {
        NO_TOLERANCES_IN_MODEL_COMPARISONS.check(ImportedClasses.tests());
    }

    /**
     * docs/testing.md, Reference models: a switch parking an unsettled difference is deleted once 2,000 cases pass at
     * two seeds; only the standard diagnostic hooks ({@code specification.survey}, {@code specification.replay}, {@code specification.try}) remain.
     */
    @Test
    void noLeftoverSwitchesInSpecifications() throws IOException {
        var found = new ArrayList<String>();
        try (var files = Files.walk(Path.of("src/test/java"))) {
            for (var file : files.filter(f -> f.toString().contains("/specification/")
                            && f.toString().endsWith(".java")
                            && !f.getFileName().toString().endsWith("ShrinkTest.java"))
                    .sorted()
                    .toList()) {
                var text = Files.readString(file);
                var matcher = SYSTEM_PROPERTY.matcher(text);
                while (matcher.find()) {
                    var prop = matcher.group(1);
                    if (!ALLOWED_SYSTEM_PROPERTIES.contains(prop)) {
                        found.add(file + ": " + prop);
                    }
                }
            }
        }
        assertThat(found)
                .as("non-diagnostic System.getProperty switches in specifications")
                .isEmpty();
    }

    /**
     * docs/testing.md, A calculator, complete, (1) and (4): every calculator has a reference model comparison test in
     * its {@code specification} sub-package (or is listed in {@code specification/coverage-verified.txt} with a
     * non-specification unit/property test suite in its package after passing JaCoCo/PIT) and a
     * {@code *PublishedExamplesTest} (unless CRA/Finance publish none).
     */
    @Test
    void everyCalculatorHasASpecificationAndPublishedExamples() throws IOException {
        var mainClasses = ImportedClasses.main();
        var testClasses = ImportedClasses.tests();
        var coverageVerified = loadCoverageVerified();
        var seenVerified = new java.util.HashSet<String>();

        var missingSpec = new ArrayList<String>();
        var missingExamples = new ArrayList<String>();
        int checked = 0;

        for (var c : mainClasses) {
            if (!RuleScopes.isCalculatorInterface(c)
                    || SECONDARY_CALCULATORS.stream().anyMatch(c::isEquivalentTo)) {
                continue;
            }
            checked++;
            String pkg = c.getPackageName();
            String specPkg = pkg + ".specification";
            if (coverageVerified.contains(c.getName())) {
                seenVerified.add(c.getName());
                boolean hasUnitSuite = testClasses.stream()
                        .anyMatch(t -> t.getPackageName().equals(pkg)
                                && t.getSimpleName().endsWith("Test")
                                && !t.getSimpleName().endsWith("PublishedExamplesTest"));
                if (!hasUnitSuite) {
                    missingSpec.add(
                            c.getName() + " (coverage-verified but missing unit/property *Test in " + pkg + ")");
                }
            } else {
                boolean hasSpec = testClasses.stream()
                        .anyMatch(t -> t.getPackageName().equals(specPkg)
                                && t.getSimpleName().endsWith("ComparisonTest"));
                if (!hasSpec) {
                    missingSpec.add(c.getName() + " (expected *ComparisonTest in " + specPkg + ")");
                }
            }
            if (NO_PUBLISHED_EXAMPLES.stream().noneMatch(c::isEquivalentTo)) {
                var exampleClasses = testClasses.stream()
                        .filter(t -> t.getPackageName().equals(pkg)
                                && t.getSimpleName().endsWith("PublishedExamplesTest"))
                        .toList();
                if (exampleClasses.isEmpty()) {
                    missingExamples.add(c.getName() + " (expected *PublishedExamplesTest in " + pkg + ")");
                } else {
                    for (var exampleClass : exampleClasses) {
                        boolean hasParameterized = exampleClass.getMethods().stream()
                                .anyMatch(m -> m.isAnnotatedWith(org.junit.jupiter.params.ParameterizedTest.class));
                        Path sourceFile = Path.of("src/test/java")
                                .resolve(exampleClass.getName().replace('.', '/') + ".java");
                        boolean loadsPublishedJson = Files.exists(sourceFile)
                                && Files.readString(sourceFile).contains("src/test/resources/published/");
                        if (!hasParameterized || !loadsPublishedJson) {
                            missingExamples.add(exampleClass.getName()
                                    + " (must run PublishedExamples JSON files from src/test/resources/published/"
                                    + " via @ParameterizedTest)");
                        }
                    }
                }
            }
        }

        var staleVerified = coverageVerified.stream()
                .filter(name -> !seenVerified.contains(name))
                .toList();

        assertThat(checked).as("calculators checked").isGreaterThanOrEqualTo(20);
        assertThat(staleVerified).as("stale entries in %s", COVERAGE_VERIFIED).isEmpty();
        assertThat(missingSpec)
                .as("calculators without a specification comparison test (or coverage-verified suite)")
                .isEmpty();
        assertThat(missingExamples)
                .as("calculators without a PublishedExamplesTest")
                .isEmpty();
    }

    private static Set<String> loadCoverageVerified() throws IOException {
        if (!Files.exists(COVERAGE_VERIFIED)) {
            return Set.of();
        }
        var out = new java.util.LinkedHashSet<String>();
        for (String line : Files.readAllLines(COVERAGE_VERIFIED)) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                out.add(trimmed);
            }
        }
        return Set.copyOf(out);
    }

    /**
     * docs/testing.md, A calculator, complete, (7): every calculator's file in {@code docs/model/} and its guide
     * section carry a {@code Not covered: docs/model/README.md, Scope} pointer.
     */
    @Test
    void everyCalculatorDocAndGuidePointsToScope() throws IOException {
        Set<String> nonCalculatorModelDocs = Set.of("README.md", "conventions.md", "stress.md", "optimizer.md");
        var missing = new ArrayList<String>();

        try (var files = Files.list(Path.of("docs/model"))) {
            for (var file : files.filter(f -> f.toString().endsWith(".md"))
                    .filter(f ->
                            !nonCalculatorModelDocs.contains(f.getFileName().toString()))
                    .sorted()
                    .toList()) {
                var text = Files.readString(file).replaceAll("\\s+", " ");
                if (!text.contains("docs/model/README.md, Scope")) {
                    missing.add(file.toString());
                }
            }
        }

        var migrated = ScopeRulesTest.migratedSlugs();
        for (var area : CALCULATOR_AREAS) {
            try (var files = Files.list(Path.of("src/main/resources/guide", area))) {
                for (var file :
                        files.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                    var raw = Files.readString(file);
                    var text = raw.replaceAll("\\s+", " ");
                    boolean hasMigratedScope = migrated.stream().anyMatch(slug -> raw.contains("- " + slug));
                    if (!hasMigratedScope && !text.contains("docs/model/README.md, Scope")) {
                        missing.add(file.toString());
                    }
                }
            }
        }

        assertThat(missing)
                .as("model docs and guide files missing a Scope pointer")
                .isEmpty();
    }

    /**
     * Published oracles live under {@code src/test/resources/published/}, never as {@code oracle-*} directories under
     * {@code src/test/resources/scenarios/} (docs/testing.md, The layers).
     */
    @Test
    void noOracleDirectoriesUnderScenarios() throws IOException {
        var found = new ArrayList<String>();
        var scenarios = Path.of("src/test/resources/scenarios");
        try (var paths = Files.walk(scenarios)) {
            for (var path : paths.filter(Files::isDirectory).sorted().toList()) {
                var name = path.getFileName().toString();
                if (name.startsWith("oracle-")) {
                    found.add(scenarios.relativize(path).toString().replace('\\', '/'));
                }
            }
        }
        assertThat(found)
                .as("oracle-* directories under src/test/resources/scenarios/ (move to src/test/resources/published/)")
                .isEmpty();
    }

    /**
     * Calculator and orchestrator tests outside {@code com.jagsits.financial.app} are plain JUnit tests, never
     * {@code @SpringBootTest} (docs/testing.md, Structural rules).
     */
    @Test
    void noNewSpringBootTestsOutsideApp() {
        var found = new java.util.TreeSet<String>();
        for (var c : ImportedClasses.tests()) {
            if (c.getPackageName().startsWith(APP)) {
                continue;
            }
            if (c.isAnnotatedWith(org.springframework.boot.test.context.SpringBootTest.class)) {
                found.add(c.getName());
            }
        }
        assertThat(found)
                .as("@SpringBootTest classes outside com.jagsits.financial.app")
                .isEmpty();
    }

    /**
     * Every endpoint directory under {@code src/test/resources/scenarios/} must contain at least one {@code invalid-*}
     * 400 scenario verifying its error-response shape on the wire.
     */
    @Test
    void everyEndpointHasAnInvalidScenario() throws IOException {
        var scenarios = Path.of("src/test/resources/scenarios");
        var missing = new java.util.TreeSet<String>();
        try (var dirs = Files.list(scenarios)) {
            for (var endpointDir : dirs.filter(Files::isDirectory).sorted().toList()) {
                boolean hasInvalid;
                try (var sub = Files.walk(endpointDir, 2)) {
                    hasInvalid = sub.filter(Files::isDirectory)
                            .anyMatch(p -> p.getFileName().toString().startsWith("invalid-"));
                }
                if (!hasInvalid) {
                    missing.add(endpointDir.getFileName().toString());
                }
            }
        }
        assertThat(missing)
                .as("scenario endpoint directories missing an invalid-* 400 scenario")
                .isEmpty();
    }

    /**
     * Every concrete logic or validator class in a calculator package governed by {@code coverage-gates.json} is
     * listed in its calculator's {@code classes} array so newly added rules cannot silently bypass branch coverage.
     * Uses bytecode inspection to detect non-trivial branching methods (covering records, nested classes, and DTOs
     * alike) rather than skipping them by name regex.
     */
    @Test
    void coverageGatesCoverEveryCalculatorLogicClass() throws IOException {
        var root = com.jagsits.financial.common.Json.mapper().readTree(Files.readString(COVERAGE_GATES));
        var gatedPackages = new java.util.TreeSet<String>();
        var listedClasses = new java.util.HashSet<String>();
        for (var entry : root.path("calculators")) {
            var calc = entry.path("calculator").asString("");
            int lastDot = calc.lastIndexOf('.');
            if (lastDot > 0) {
                gatedPackages.add(calc.substring(0, lastDot));
            }
            for (var cls : entry.path("classes")) {
                listedClasses.add(cls.asString("").replace('/', '.'));
            }
        }
        var missing = new java.util.TreeSet<String>();
        for (var c : ImportedClasses.main()) {
            boolean isValidator = c.isAssignableTo(jakarta.validation.ConstraintValidator.class);
            if (!gatedPackages.contains(c.getPackageName())
                    || c.isInterface()
                    || c.isEnum()
                    || c.isAnnotation()
                    || c.isAnonymousClass()
                    || c.getModifiers().contains(com.tngtech.archunit.core.domain.JavaModifier.ABSTRACT)) {
                continue;
            }
            var simple = c.getSimpleName();
            if (!isValidator
                    && (simple.endsWith("BeanConfig")
                            || simple.endsWith("Controller")
                            || simple.endsWith("Builder")
                            || simple.endsWith("BuilderImpl")
                            || simple.endsWith("Tables")
                            || hasTablesAncestor(c)
                            || simple.endsWith("Rules")
                            || simple.endsWith("Policy")
                            || simple.endsWith("Tool")
                            || simple.endsWith("Exception")
                            || simple.equals("package-info"))) {
                continue;
            }
            boolean hasCustomLogic = isValidator || hasNonTrivialBranchingMethod(c);
            boolean covered = listedClasses.contains(c.getName()) || hasListedAncestor(c, listedClasses);
            if (hasCustomLogic && !covered) {
                missing.add(c.getName());
            }
        }
        assertThat(missing)
                .as("calculator logic/validator classes omitted from %s", COVERAGE_GATES)
                .isEmpty();
    }

    private static boolean hasTablesAncestor(JavaClass c) {
        for (var anc = c.getEnclosingClass(); anc.isPresent(); anc = anc.get().getEnclosingClass()) {
            if (anc.get().getSimpleName().endsWith("Tables")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasListedAncestor(JavaClass c, Set<String> listedClasses) {
        for (var anc = c.getEnclosingClass(); anc.isPresent(); anc = anc.get().getEnclosingClass()) {
            if (listedClasses.contains(anc.get().getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNonTrivialBranchingMethod(JavaClass c) throws IOException {
        var classFile = Path.of("target/classes", c.getName().replace('.', '/') + ".class");
        if (!Files.exists(classFile)) {
            throw new IllegalStateException("Missing compiled class file: " + classFile);
        }
        var model = java.lang.classfile.ClassFile.of().parse(classFile);
        var selfDesc = "L" + c.getName().replace('.', '/') + ";";
        for (var method : model.methods()) {
            var name = method.methodName().stringValue();
            boolean isLombokWith = name.length() > 4
                    && name.startsWith("with")
                    && Character.isUpperCase(name.charAt(4))
                    && method.methodTypeSymbol().parameterCount() == 1
                    && method.methodTypeSymbol().returnType().descriptorString().equals(selfDesc);
            if (name.equals("<init>")
                    || name.equals("<clinit>")
                    || name.equals("equals")
                    || name.equals("hashCode")
                    || name.equals("toString")
                    || name.equals("canEqual")
                    || name.equals("builder")
                    || name.equals("toBuilder")
                    || isLombokWith
                    || name.startsWith("$default$")
                    || method.flags().has(java.lang.reflect.AccessFlag.BRIDGE)
                    || (method.flags().has(java.lang.reflect.AccessFlag.SYNTHETIC) && !name.startsWith("lambda$"))) {
                continue;
            }
            var code = method.code();
            if (code.isEmpty()) {
                continue;
            }
            int nonNullBranches = 0;
            for (var element : code.get()) {
                if (element instanceof java.lang.classfile.instruction.LookupSwitchInstruction
                        || element instanceof java.lang.classfile.instruction.TableSwitchInstruction) {
                    return true;
                }
                if (element instanceof java.lang.classfile.instruction.BranchInstruction br) {
                    var op = br.opcode();
                    if (op != java.lang.classfile.Opcode.GOTO
                            && op != java.lang.classfile.Opcode.GOTO_W
                            && op != java.lang.classfile.Opcode.IFNULL
                            && op != java.lang.classfile.Opcode.IFNONNULL) {
                        nonNullBranches++;
                    }
                }
            }
            if (nonNullBranches > 0) {
                return true;
            }
        }
        return false;
    }
}
