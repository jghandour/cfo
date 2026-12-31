package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.ACCOUNTING;
import static com.jagsits.financial.RuleScopes.ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES;
import static com.jagsits.financial.RuleScopes.APP;
import static com.jagsits.financial.RuleScopes.BASE;
import static com.jagsits.financial.RuleScopes.COMMON;
import static com.jagsits.financial.RuleScopes.CORPORATE_PACKAGES;
import static com.jagsits.financial.RuleScopes.ESTATE;
import static com.jagsits.financial.RuleScopes.NON_ESTATE_CALCULATOR_PACKAGES;
import static com.jagsits.financial.RuleScopes.PERSONAL_PACKAGES;
import static com.jagsits.financial.RuleScopes.PLANNING;
import static com.jagsits.financial.RuleScopes.SHARED_PACKAGES;
import static com.jagsits.financial.RuleScopes.elementType;
import static com.jagsits.financial.RuleScopes.inApplication;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.app.CfoApplication;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Calculators;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.validation.RequestNormalizer;
import com.jagsits.financial.payroll.EmployerPayroll;
import com.jagsits.financial.payroll.PayPeriodCalculator;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.Validator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The package rules (docs/architecture.md, Package rules). */
// Executed via archRules() using ImportedClasses.main() so the bytecode graph is imported once per fork.
@SuppressWarnings("unused")
@Tag("rules")
class ArchitectureRulesTest {

    @TestFactory
    Stream<DynamicTest> archRules() {
        return ImportedClasses.ruleTests(ArchitectureRulesTest.class, ImportedClasses::main);
    }

    static final ArchRule personalDoesNotDependOnCorporate = noClasses()
            .that()
            .resideInAnyPackage(PERSONAL_PACKAGES)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(CORPORATE_PACKAGES);

    static final ArchRule corporateDoesNotDependOnPersonal = noClasses()
            .that()
            .resideInAnyPackage(CORPORATE_PACKAGES)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(PERSONAL_PACKAGES);

    static final ArchRule sharedPackagesDependOnNeitherSide = noClasses()
            .that()
            .resideInAnyPackage(SHARED_PACKAGES)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(ArrayUtils.addAll(PERSONAL_PACKAGES, CORPORATE_PACKAGES));

    /** Optimization and simulation → projection: a search and a stress test run projections. */
    static final ArchRule onlyTheApplicationAndOptimizationDependOnProjection = noClasses()
            .that()
            .resideOutsideOfPackages(
                    PLANNING + ".projection..", PLANNING + ".optimization..", PLANNING + ".simulation..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(PLANNING + ".projection..");

    static final ArchRule onlyTheApplicationDependsOnOptimization = noClasses()
            .that()
            .resideOutsideOfPackages(PLANNING + ".optimization..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(PLANNING + ".optimization..");

    /** Optimization → simulation: a search judges its candidates under the stress presets. */
    static final ArchRule onlyTheApplicationAndOptimizationDependOnSimulation = noClasses()
            .that()
            .resideOutsideOfPackages(PLANNING + ".simulation..", PLANNING + ".optimization..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(PLANNING + ".simulation..");

    /**
     * What's about a death: the one area besides {@code projection} that combines the personal and corporate
     * calculators.
     */
    static final ArchRule estateDependsOnlyOnCalculatorsAndCommon = noClasses()
            .that()
            .resideInAPackage(ESTATE + "..")
            .should()
            .dependOnClassesThat(resideInAPackage(BASE + "..")
                    .and(resideOutsideOfPackages(
                            ArrayUtils.addAll(NON_ESTATE_CALCULATOR_PACKAGES, COMMON + "..", ESTATE + ".."))));

    static final ArchRule onlyTheProjectionShareholderAndApplicationDependOnEstate = noClasses()
            .that()
            .resideOutsideOfPackages(ESTATE + "..", PLANNING + ".projection..", PLANNING + ".shareholder..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(ESTATE + "..");

    /** What's about people owning corporations: it combines both sides, so only the projection uses it. */
    static final ArchRule onlyTheProjectionAndApplicationDependOnShareholder = noClasses()
            .that()
            .resideOutsideOfPackages(PLANNING + ".shareholder..", PLANNING + ".projection..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(PLANNING + ".shareholder..");

    /** What happened, beside what the plan says might: a corporation's books need only its calculators. */
    static final ArchRule accountingDependsOnlyOnCommonAndCorporate = noClasses()
            .that()
            .resideInAPackage(ACCOUNTING + "..")
            .should()
            .dependOnClassesThat(resideInAPackage(BASE + "..")
                    .and(resideOutsideOfPackages(COMMON + "..", BASE + ".corporate..", ACCOUNTING + "..")))
            .allowEmptyShould(true);

    /** The application connects the books with the plan: neither uses the other. */
    static final ArchRule onlyTheApplicationDependsOnAccounting = noClasses()
            .that()
            .resideOutsideOfPackages(ACCOUNTING + "..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(ACCOUNTING + "..");

    /** The plan is built on the calculators; nothing but the application builds on the plan. */
    static final ArchRule onlyTheApplicationDependsOnThePlan = noClasses()
            .that()
            .resideOutsideOfPackages(PLANNING + "..", APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(PLANNING + "..");

    /** {@code common} is the shared foundation: it depends on no area above it. */
    static final ArchRule commonDependsOnlyOnCommon = noClasses()
            .that()
            .resideInAPackage(COMMON + "..")
            .should()
            .dependOnClassesThat(resideInAPackage(BASE + "..").and(resideOutsideOfPackages(COMMON + "..")));

    /** {@code app} is the outermost layer: nothing outside it depends on it. */
    static final ArchRule nothingOutsideAppDependsOnApp = noClasses()
            .that()
            .resideOutsideOfPackage(APP + "..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(APP + "..");

    /** Top-level areas and {@code planning} verticals form an acyclic graph. */
    static final ArchRule areasHaveNoCycles =
            slices().matching(BASE + ".(*)..").should().beFreeOfCycles();

    static final ArchRule planningVerticalsHaveNoCycles =
            slices().matching(PLANNING + ".(*)..").should().beFreeOfCycles();

    /**
     * Only {@code *BeanConfig} classes and {@code common.reference} read reference files (docs/code.md, Reference
     * data): calculation code takes parsed tables through its constructor.
     */
    static final ArchRule onlyBeanConfigsUseReferenceData = noClasses()
            .that()
            .haveSimpleNameNotEndingWith("BeanConfig")
            .and()
            .resideOutsideOfPackage(COMMON + ".reference..")
            .should()
            .dependOnClassesThat()
            .areAssignableTo(ReferenceData.class);

    /**
     * Calculators validate nothing (docs/architecture.md, Validation): {@code calculate} takes a valid request, and
     * the edges validate once.
     */
    static final ArchRule calculatorsValidateNothing = noClasses()
            .that()
            .resideInAnyPackage(ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES)
            .and(DescribedPredicate.describe(
                    "are not a controller, normalizer, bean config or DefaultCppInputs",
                    c -> !isEdgeOrConfig(c)
                            && !c.getName().startsWith(BASE + ".personal.benefit.cpp.DefaultCppInputs")))
            .should()
            .dependOnClassesThat()
            .areAssignableTo(Validator.class)
            .orShould()
            .dependOnClassesThat()
            .areAssignableTo(RequestNormalizer.class);

    private static boolean isEdgeOrConfig(JavaClass type) {
        var current = type;
        while (current.getEnclosingClass().isPresent()) {
            current = current.getEnclosingClass().get();
        }
        return current.getSimpleName().endsWith("Controller")
                || current.getSimpleName().endsWith("Normalizer")
                || current.getSimpleName().endsWith("BeanConfig");
    }

    /** Every calculator says which tables a year reads, so its endpoint can offer the years it computes. */
    static final ArchRule calculatorsAreCalculators = classes()
            .that()
            .resideInAnyPackage(ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES)
            .and()
            .areInterfaces()
            .and()
            .arePublic()
            .and()
            .haveNameMatching(".*(Calculator|Estimator|Planner)")
            .should()
            .beAssignableTo(Calculator.class);

    static final ArchRule calculatorsDependOnlyOnCommonAndCalculators = noClasses()
            .that()
            .resideInAnyPackage(NON_ESTATE_CALCULATOR_PACKAGES)
            .should()
            .dependOnClassesThat(resideInAPackage(BASE + "..")
                    .and(resideOutsideOfPackages(ArrayUtils.add(NON_ESTATE_CALCULATOR_PACKAGES, COMMON + ".."))));

    /**
     * A pay's deductions and the remitting rules are the payroll calculator's internals: the projection asks its entry
     * point.
     */
    static final ArchRule payrollPiecesStayInPayroll = noClasses()
            .that()
            .resideOutsideOfPackage(BASE + ".payroll..")
            .should()
            .dependOnClassesThat()
            .belongToAnyOf(PayPeriodCalculator.class, EmployerPayroll.class);

    /**
     * A validator checks the request's own facts and the reference tables, never a calculation: a rule on a figure the
     * calculation works out is its calculator's, in its one {@code calculate}. So a validator's code (the validator, the
     * {@code @Constraint} it belongs to, and their nested and anonymous classes) reaches, by its calls, field accesses,
     * signatures, class literals, instanceof checks and supertypes (not annotations: one on the request may name a
     * calculator without calling it), only what's outside the application, {@code common} but a calculator or an
     * engine (bar the {@code Calculator} interface and {@code Calculators}, the tables a calculator reads), the request
     * model it validates ({@link #validatedModel}), other validators' code, and reference data:
     * types named {@code *Rules} or {@code *Tables} and theirs, which {@link #rulesAndTablesCalculateNothing} holds to
     * lookups, and {@link ReferenceFile}s.
     */
    static final ArchRule validatorsCalculateNothing = classes()
            .that(DescribedPredicate.describe("are a validator's code", ArchitectureRulesTest::isValidatorCode))
            .should(new ArchCondition<>("reach only the request they validate, common, validators and reference data") {
                @Override
                public void check(JavaClass origin, ConditionEvents events) {
                    Set<JavaClass> model = validatedModel(origin);
                    for (JavaClass target : codeDependencies(origin)) {
                        if (!allowedToValidators(target, model)) {
                            events.add(SimpleConditionEvent.violated(
                                    origin, origin.getName() + " reaches " + target.getName()));
                        }
                    }
                }
            });

    /**
     * The rules and tables a validator may read, and their implementations, reach no calculator or engine, through any
     * of the application's classes they use.
     */
    static final ArchRule rulesAndTablesCalculateNothing = classes()
            .that(DescribedPredicate.describe(
                    "are rules or tables or implement them",
                    (JavaClass c) -> isRulesOrTables(c)
                            || c.getAllRawInterfaces().stream().anyMatch(ArchitectureRulesTest::isRulesOrTables)))
            .should(new ArchCondition<>("reach no calculator or engine") {
                @Override
                public void check(JavaClass origin, ConditionEvents events) {
                    var seen = new HashSet<>(List.of(origin));
                    var next = new ArrayDeque<>(List.of(origin));
                    while (!next.isEmpty()) {
                        JavaClass at = next.removeFirst();
                        for (JavaClass dependency : codeDependencies(at)) {
                            JavaClass target = elementType(dependency);
                            if (!inApplication(target) || !seen.add(target)) {
                                continue;
                            }
                            if (calculates(target)) {
                                events.add(SimpleConditionEvent.violated(
                                        origin,
                                        origin.getName() + " reaches " + target.getName() + " from " + at.getName()));
                            } else {
                                next.add(target);
                            }
                        }
                    }
                }
            });

    static final ArchRule verticalsExposeOnlyTheirTopPackage = classes()
            .should(new ArchCondition<>("use another vertical only through its top package") {
                @Override
                public void check(JavaClass origin, ConditionEvents events) {
                    for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                        String target = dependency.getTargetClass().getPackageName();
                        if (!target.startsWith(BASE + ".")) {
                            continue;
                        }
                        String vertical = RuleScopes.vertical(target);
                        boolean internal = !target.equals(vertical);
                        boolean outside = !(origin.getPackageName() + ".").startsWith(vertical + ".");
                        if (internal && outside) {
                            events.add(SimpleConditionEvent.violated(
                                    dependency, dependency.getDescription() + " reaches inside " + vertical));
                        }
                    }
                }
            });

    /**
     * Every main package under {@link RuleScopes#BASE} must be classified in {@link RuleScopes} so a new top-level
     * area, {@code planning} vertical, or calculator vertical cannot silently bypass structural rules.
     */
    @Test
    void everyMainPackageIsClassifiedInRuleScopes() {
        var classes = ImportedClasses.main();
        var knownPlanningVerticals = new HashSet<String>();
        knownPlanningVerticals.addAll(RuleScopes.SHARED_PLANNING_VERTICALS);
        knownPlanningVerticals.add("household");
        knownPlanningVerticals.add("corporation");
        knownPlanningVerticals.addAll(RuleScopes.PLANNING_ORCHESTRATION_VERTICALS);
        assertThat(knownPlanningVerticals)
                .as("planning vertical groups in RuleScopes must be pairwise disjoint")
                .hasSize(RuleScopes.SHARED_PLANNING_VERTICALS.size()
                        + RuleScopes.PLANNING_ORCHESTRATION_VERTICALS.size()
                        + 2);
        var seenPlanningVerticals = new HashSet<String>();

        var knownCalculatorVerticals = Set.copyOf(RuleScopes.CALCULATOR_VERTICALS);
        var seenCalculatorVerticals = new HashSet<String>();

        var unclassifiedAreas = new TreeSet<String>();
        var unclassifiedPlanningVerticals = new TreeSet<String>();
        var unclassifiedCalculatorVerticals = new TreeSet<String>();

        for (var c : classes) {
            String pkg = c.getPackageName();
            if (pkg.equals(BASE)) {
                unclassifiedAreas.add(pkg);
                continue;
            }
            if (!pkg.startsWith(BASE + ".")) {
                continue;
            }
            String afterBase = Strings.CS.removeStart(pkg, BASE + ".");
            int dot = afterBase.indexOf('.');
            String area = dot >= 0 ? afterBase.substring(0, dot) : afterBase;
            if (!RuleScopes.ALL_TOP_LEVEL_AREAS.contains(area)) {
                unclassifiedAreas.add(area);
            }
            if (pkg.equals(PLANNING)) {
                unclassifiedPlanningVerticals.add(pkg);
            } else if (pkg.startsWith(PLANNING + ".")) {
                String afterPlanning = Strings.CS.removeStart(pkg, PLANNING + ".");
                int planDot = afterPlanning.indexOf('.');
                String planningVertical = planDot >= 0 ? afterPlanning.substring(0, planDot) : afterPlanning;
                seenPlanningVerticals.add(planningVertical);
                if (!knownPlanningVerticals.contains(planningVertical)) {
                    unclassifiedPlanningVerticals.add(planningVertical);
                }
            }
            if (RuleScopes.isInCalculatorArea(c)) {
                String calcVertical = RuleScopes.vertical(pkg);
                seenCalculatorVerticals.add(calcVertical);
                if (!knownCalculatorVerticals.contains(calcVertical)) {
                    unclassifiedCalculatorVerticals.add(calcVertical);
                }
            }
        }

        var stalePlanningVerticals = new TreeSet<>(knownPlanningVerticals);
        stalePlanningVerticals.removeAll(seenPlanningVerticals);
        var staleCalculatorVerticals = new TreeSet<>(RuleScopes.CALCULATOR_VERTICALS);
        staleCalculatorVerticals.removeAll(seenCalculatorVerticals);

        assertThat(unclassifiedAreas)
                .as("top-level areas under %s missing from RuleScopes.ALL_TOP_LEVEL_AREAS", BASE)
                .isEmpty();
        assertThat(unclassifiedPlanningVerticals)
                .as("planning verticals missing from RuleScopes")
                .isEmpty();
        assertThat(stalePlanningVerticals)
                .as("stale planning verticals in RuleScopes with no classes in main")
                .isEmpty();
        assertThat(unclassifiedCalculatorVerticals)
                .as("calculator verticals missing from RuleScopes.CALCULATOR_VERTICALS")
                .isEmpty();
        assertThat(staleCalculatorVerticals)
                .as("stale entries in RuleScopes.CALCULATOR_VERTICALS with no classes in main")
                .isEmpty();
    }

    /**
     * A response (in {@code planning} or a composite calculator) embeds its calculator's response rather than restating
     * any {@code @FormLine} already carried on that single embedded response (docs/api.md, Shared types).
     */
    @Test
    void responsesDoNotDuplicateEmbeddedFormLines() {
        JavaClasses classes = ImportedClasses.main();
        var responses = RuleScopes.responseModels(classes);
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (javaClass.isInterface()
                    || javaClass.isEnum()
                    || javaClass.getSimpleName().endsWith("Builder")
                    || !responses.contains(javaClass)) {
                continue;
            }
            var ownLines = ownFormLines(javaClass);
            if (ownLines.isEmpty()) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)) {
                    continue;
                }
                var embedded = unwrappedResponseFieldType(field);
                if (embedded == null
                        || embedded.equals(javaClass)
                        || !inApplication(embedded)
                        || embedded.isEnum()
                        || isPriorOrOtherEntityField(field.getName())) {
                    continue;
                }
                var embeddedLines = transitiveFormLines(embedded);
                for (var entry : ownLines.entrySet()) {
                    if (!entry.getKey().equals(field.getName())) {
                        for (var lineKey : entry.getValue()) {
                            if (embeddedLines.contains(lineKey)) {
                                violations.add(javaClass.getName() + "." + entry.getKey() + " duplicates " + lineKey
                                        + " already on " + field.getName() + " (" + embedded.getSimpleName() + ")");
                            }
                        }
                    }
                }
            }
        }
        assertThat(violations)
                .as("responses duplicating @FormLine already on an embedded response")
                .isEmpty();
    }

    /**
     * Entities carrying a required {@code id} are keyed in a {@code Map<String, ...>} in responses, never a
     * {@code List} (docs/api.md). {@code @JsonIgnore} internal fields, elements with an optional ({@code @Nullable})
     * {@code id}, and multi-period trust filings carrying {@code trustId} beside {@code year} or {@code taxYearEnd}
     * (where a trust/GRE may file more than one taxation year in a calendar year) are excluded.
     */
    @Test
    void responseEntitiesWithIdsAreMaps() {
        JavaClasses classes = ImportedClasses.main();
        var responses = RuleScopes.responseModels(classes);
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (javaClass.isInterface()
                    || javaClass.isEnum()
                    || !isPubliclyReachable(javaClass)
                    || javaClass.getSimpleName().endsWith("Builder")
                    || !responses.contains(javaClass)) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC) || field.isAnnotatedWith(JsonIgnore.class)) {
                    continue;
                }
                var elem = listElementType(field.getType());
                if (elem != null && inApplication(elem) && carriesUniqueEntityId(elem)) {
                    violations.add(
                            javaClass.getName() + "." + field.getName() + " (List<" + elem.getSimpleName() + ">)");
                }
            }
        }
        assertThat(violations)
                .as("response List fields whose element carries an id (use Map)")
                .isEmpty();
    }

    private static boolean carriesUniqueEntityId(JavaClass elem) {
        // BudgetSummary.Line echoes unvalidated rows being edited on the Budget page, where two rows may share an id
        // (DefaultBudgetSummarizer: "An id given twice (a row being edited) counts once"), so Section.lines is
        // positional rather than a map keyed by unique id. WindUpPaidOut.ShareClass preserves the request's
        // shareClasses list order beside WindUpPaidOut.Shareholder.
        if (elem.getName().equals(PLANNING + ".budget.BudgetSummarizer$BudgetSummary$Line")
                || elem.getName().equals(BASE + ".corporate.tax.WindUpPaidOut$ShareClass")) {
            return false;
        }
        var idField = elem.tryGetField("id");
        if (idField.isPresent() && !isNullableField(idField.get())) {
            return true;
        }
        if (elem.tryGetField("trustId").isPresent()) {
            boolean multiPeriod = elem.tryGetField("year").isPresent()
                    || elem.tryGetField("taxYearEnd").isPresent();
            return !multiPeriod;
        }
        return false;
    }

    private static boolean isNullableField(JavaField field) {
        try {
            var reflected = field.reflect();
            return reflected.isAnnotationPresent(Nullable.class)
                    || reflected.getAnnotatedType().isAnnotationPresent(Nullable.class);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /**
     * The projection is dumb about the law (docs/architecture.md, Principles): calculation methods in {@code planning}
     * carry no {@code @Statute} annotations (record component accessors and model fields documenting an input's or
     * output's statutory basis are excluded).
     */
    @Test
    void planningAppliesNoLawDirectly() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (!javaClass.getPackageName().startsWith(PLANNING)) {
                continue;
            }
            for (var method : javaClass.getMethods()) {
                if (javaClass.isRecord()
                        && method.getRawParameterTypes().isEmpty()
                        && javaClass.tryGetField(method.getName()).isPresent()) {
                    continue;
                }
                try {
                    if (method.reflect().getAnnotationsByType(Statute.class).length > 0) {
                        violations.add(javaClass.getName() + "." + method.getName());
                    }
                } catch (RuntimeException ignored) {
                    // Synthetic or unreflectable method
                }
            }
        }
        assertThat(violations)
                .as("@Statute-annotated calculation methods in planning")
                .isEmpty();
    }

    /**
     * Component scanning is banned (docs/code.md, Spring): every {@code @RestController},
     * {@code @RestControllerAdvice}, and public {@link Calculator} sub-interface must be registered by a {@code @Bean}
     * method in a {@code *BeanConfig} class transitively imported by {@link CfoApplication}, and every
     * {@code *BeanConfig} in the application must be transitively imported by {@link CfoApplication}.
     */
    @Test
    void everyControllerAndCalculatorHasABean() {
        JavaClasses classes = ImportedClasses.main();
        var byName = new HashMap<String, JavaClass>();
        for (var javaClass : classes) {
            byName.put(javaClass.getName(), javaClass);
        }
        var reachableConfigs = reachableImportedConfigs(CfoApplication.class, byName);
        var beanReturnTypes = new HashSet<JavaClass>();
        var constructedInBeans = new HashSet<JavaClass>();
        for (var javaClass : reachableConfigs) {
            if (!javaClass.getSimpleName().endsWith("BeanConfig")) {
                continue;
            }
            for (var method : javaClass.getMethods()) {
                if (!method.isAnnotatedWith(Bean.class)) {
                    continue;
                }
                beanReturnTypes.add(method.getRawReturnType());
                for (var call : method.getConstructorCallsFromSelf()) {
                    constructedInBeans.add(call.getTargetOwner());
                }
            }
        }
        var violations = new TreeSet<String>();
        int checkedBeanConfigs = 0;
        int checkedControllers = 0;
        int checkedCalculators = 0;
        for (var javaClass : classes) {
            if (javaClass.getSimpleName().endsWith("BeanConfig")) {
                checkedBeanConfigs++;
                if (!reachableConfigs.contains(javaClass)) {
                    violations.add(javaClass.getName() + " is not transitively imported by CfoApplication");
                }
            }
            if (javaClass.isAnnotatedWith(RestController.class)
                    || javaClass.isAnnotatedWith(RestControllerAdvice.class)) {
                checkedControllers++;
                if (!beanReturnTypes.contains(javaClass) && !constructedInBeans.contains(javaClass)) {
                    violations.add(javaClass.getName()
                            + " has no @Bean in a *BeanConfig transitively imported by CfoApplication");
                }
            }
            if (RuleScopes.isCalculatorInterface(javaClass)
                    && javaClass.getModifiers().contains(JavaModifier.PUBLIC)) {
                checkedCalculators++;
                if (!beanReturnTypes.contains(javaClass)) {
                    violations.add(javaClass.getName()
                            + " has no @Bean returning it in a *BeanConfig transitively imported by CfoApplication");
                }
            }
        }
        assertThat(checkedBeanConfigs).as("*BeanConfig classes checked").isGreaterThan(20);
        assertThat(checkedControllers).as("controllers checked").isGreaterThan(20);
        assertThat(checkedCalculators).as("calculator interfaces checked").isGreaterThan(20);
        assertThat(violations)
                .as("orphan *BeanConfigs or controllers, advices, or public Calculator interfaces missing a @Bean")
                .isEmpty();
    }

    private static Set<JavaClass> reachableImportedConfigs(Class<?> root, Map<String, JavaClass> byName) {
        var visited = new HashSet<Class<?>>();
        var queue = new ArrayDeque<Class<?>>();
        visited.add(root);
        queue.add(root);
        var reachable = new HashSet<JavaClass>();
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            var javaClass = byName.get(current.getName());
            if (javaClass != null) {
                reachable.add(javaClass);
            }
            var imported = new ArrayList<Class<?>>();
            collectImportedConfigs(current, new HashSet<>(), imported);
            for (var next : imported) {
                if (next.getName().startsWith(BASE + ".") && visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return reachable;
    }

    private static void collectImportedConfigs(Class<?> source, Set<Class<?>> visitedAnnotations, List<Class<?>> out) {
        for (var ann : source.getAnnotations()) {
            if (ann instanceof Import imp) {
                out.addAll(List.of(imp.value()));
            } else if (visitedAnnotations.add(ann.annotationType())) {
                collectImportedConfigs(ann.annotationType(), visitedAnnotations, out);
            }
        }
    }

    private static boolean isPubliclyReachable(JavaClass c) {
        for (var at = c; at != null; at = at.getEnclosingClass().orElse(null)) {
            if (!at.getModifiers().contains(JavaModifier.PUBLIC)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPriorOrOtherEntityField(String fieldName) {
        return fieldName.equals("nextOpening")
                || fieldName.equals("nextYearBeforeLast")
                || fieldName.equals("receivedOnWindingUp")
                || fieldName.equals("woundUpSubsidiaries")
                || fieldName.equals("schedule6Filed")
                || fieldName.equals("request");
    }

    /** Returns the single embedded response type of a non-collection field (unwrapping NominalAndReal if present). */
    private static JavaClass unwrappedResponseFieldType(JavaField field) {
        var raw = field.getRawType();
        if (raw.isAssignableTo(Iterable.class) || raw.isAssignableTo(Map.class)) {
            return null;
        }
        if (raw.getSimpleName().equals("NominalAndReal")
                && field.getType() instanceof JavaParameterizedType parameterized
                && !parameterized.getActualTypeArguments().isEmpty()) {
            return parameterized.getActualTypeArguments().getFirst().toErasure();
        }
        return raw;
    }

    /** Element type of a List<T> or List<NominalAndReal<T>> field, or null if not a List. */
    private static JavaClass listElementType(JavaType type) {
        if (!type.toErasure().isEquivalentTo(List.class)
                || !(type instanceof JavaParameterizedType parameterized)
                || parameterized.getActualTypeArguments().isEmpty()) {
            return null;
        }
        var arg = parameterized.getActualTypeArguments().getFirst();
        if (arg.toErasure().getSimpleName().equals("NominalAndReal")
                && arg instanceof JavaParameterizedType wrapped
                && !wrapped.getActualTypeArguments().isEmpty()) {
            return wrapped.getActualTypeArguments().getFirst().toErasure();
        }
        return arg.toErasure();
    }

    private static Map<String, Set<String>> ownFormLines(JavaClass c) {
        var byField = new LinkedHashMap<String, Set<String>>();
        for (var field : c.getFields()) {
            if (field.getModifiers().contains(JavaModifier.STATIC) || field.isAnnotatedWith(JsonIgnore.class)) {
                continue;
            }
            var lines = formLinesOn(field);
            if (!lines.isEmpty()) {
                byField.put(field.getName(), lines);
            }
        }
        return byField;
    }

    private static Set<String> formLinesOn(JavaField field) {
        var lines = new TreeSet<String>();
        try {
            var reflected = field.reflect();
            for (var ann : reflected.getAnnotationsByType(FormLine.class)) {
                lines.add(ann.form() + ":" + ann.line());
            }
        } catch (RuntimeException ignored) {
            // Unreflectable synthetic field
        }
        return lines;
    }

    private static Set<JavaClass> embeddedTypes(JavaField field) {
        var types = new HashSet<JavaClass>();
        for (var raw : field.getType().getAllInvolvedRawTypes()) {
            var elem = elementType(raw);
            if (inApplication(elem) && !elem.isEnum()) {
                types.add(elem);
            }
        }
        return types;
    }

    private static Set<String> transitiveFormLines(JavaClass root) {
        var lines = new TreeSet<String>();
        var seen = new HashSet<JavaClass>();
        var queue = new ArrayDeque<JavaClass>();
        queue.add(root);
        while (!queue.isEmpty()) {
            var at = queue.removeFirst();
            if (!seen.add(at) || !inApplication(at) || at.isEnum()) {
                continue;
            }
            for (var field : at.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC) || field.isAnnotatedWith(JsonIgnore.class)) {
                    continue;
                }
                lines.addAll(formLinesOn(field));
                for (var next : embeddedTypes(field)) {
                    if (!seen.contains(next)) {
                        queue.add(next);
                    }
                }
            }
        }
        return lines;
    }

    /** A calculator (but the interface and the tables it reads through it) or an engine. */
    private static boolean calculates(JavaClass c) {
        return inApplication(c)
                && !c.isEquivalentTo(Calculator.class)
                && !c.isEquivalentTo(Calculators.class)
                && (c.isAssignableTo(Calculator.class) || c.getSimpleName().matches(".+Engine"));
    }

    /** A type named {@code *Rules} or {@code *Tables}, or one nested in it. */
    private static boolean isRulesOrTables(JavaClass c) {
        return inApplication(c) && outermost(c).getSimpleName().matches(".+(Rules|Tables)");
    }

    /** In a validation package, or a validator or {@code @Constraint} annotation type or nested in one. */
    private static boolean isValidatorCode(JavaClass c) {
        if (c.getPackageName().endsWith(".validation")) {
            return true;
        }
        for (JavaClass at = c; at != null; at = at.getEnclosingClass().orElse(null)) {
            if (at.isAssignableTo(ConstraintValidator.class) || at.isAnnotatedWith(Constraint.class)) {
                return true;
            }
        }
        return false;
    }

    private static boolean allowedToValidators(JavaClass dependency, Set<JavaClass> model) {
        JavaClass target = elementType(dependency);
        if (!inApplication(target)) {
            return true;
        }
        return !calculates(target)
                && (target.getPackageName().startsWith(COMMON)
                        || model.contains(target)
                        || isValidatorCode(target)
                        || isRulesOrTables(target)
                        || target.isAssignableTo(ReferenceFile.class));
    }

    private static final Pattern PROPERTY_METHOD = Pattern.compile("(get|find|is)[A-Z].*");
    private static final Map<Set<JavaClass>, Set<JavaClass>> VALIDATED_MODEL_CACHE = new ConcurrentHashMap<>();
    private static volatile @Nullable Map<JavaClass, List<JavaClass>> nestedByOutermost;

    private static List<JavaClass> nestedClassesOf(JavaClass top) {
        var index = nestedByOutermost;
        if (index == null) {
            var built = new HashMap<JavaClass, List<JavaClass>>();
            for (var c : ImportedClasses.main()) {
                built.computeIfAbsent(outermost(c), _ -> new ArrayList<>()).add(c);
            }
            nestedByOutermost = built;
            index = built;
        }
        return index.getOrDefault(top, List.of());
    }

    /**
     * The request model a validator's code validates. It starts from the validated types (each {@code
     * ConstraintValidator}'s second type argument in the enclosing chain, or those of the {@code @Constraint}'s
     * validators: every raw type in them, and the class each is nested in) and the constraint's attribute types, and
     * follows each type's field types, superclass, subclasses and the classes nested in its outermost class. Each type's
     * interfaces, its public {@code get*}, {@code find*} and {@code is*} methods' types, and the types its other methods
     * return from its own package (its value types: a tax year, a death's estate taxation years, the order of a day's
     * deaths) are the request's too, as leaves, not followed. {@code common} is allowed whole, so not followed.
     */
    private static Set<JavaClass> validatedModel(JavaClass c) {
        var validated = new ArrayList<JavaType>();
        for (JavaClass at = c; at != null; at = at.getEnclosingClass().orElse(null)) {
            validatedType(at).ifPresent(validated::add);
            if (at.isAnnotation() && at.isAnnotatedWith(Constraint.class)) {
                at.getMethods().forEach(attribute -> validated.add(attribute.getReturnType()));
            }
            at.tryGetAnnotationOfType(Constraint.class.getName())
                    .flatMap(constraint -> constraint.get("validatedBy"))
                    .ifPresent(validators -> {
                        for (Object validator : (Object[]) validators) {
                            validatedType((JavaClass) validator).ifPresent(validated::add);
                        }
                    });
        }
        var seeds = new HashSet<JavaClass>();
        for (JavaType type : validated) {
            for (JavaClass raw : type.getAllInvolvedRawTypes()) {
                seeds.add(elementType(raw));
                raw.getEnclosingClass().ifPresent(seeds::add);
            }
        }
        if (seeds.isEmpty()) {
            return Set.of();
        }
        return VALIDATED_MODEL_CACHE.computeIfAbsent(Set.copyOf(seeds), ArchitectureRulesTest::expandValidatedModel);
    }

    private static Set<JavaClass> expandValidatedModel(Set<JavaClass> seeds) {
        var next = new ArrayDeque<>(seeds);
        var model = new HashSet<JavaClass>();
        var leaves = new HashSet<JavaClass>();
        while (!next.isEmpty()) {
            JavaClass type = next.removeFirst();
            if (!inApplication(type) || type.getPackageName().startsWith(COMMON) || !model.add(type)) {
                continue;
            }
            type.getRawSuperclass().ifPresent(next::add);
            next.addAll(type.getSubclasses());
            next.addAll(nestedClassesOf(outermost(type)));
            for (JavaField field : type.getFields()) {
                field.getType().getAllInvolvedRawTypes().forEach(raw -> next.add(elementType(raw)));
            }
            leaves.addAll(type.getAllRawInterfaces());
            for (JavaMethod method : type.getMethods()) {
                Set<JavaModifier> modifiers = method.getModifiers();
                if (modifiers.contains(JavaModifier.STATIC)) {
                    continue;
                }
                boolean property = modifiers.contains(JavaModifier.PUBLIC)
                        && PROPERTY_METHOD.matcher(method.getName()).matches();
                for (JavaClass raw : method.getReturnType().getAllInvolvedRawTypes()) {
                    JavaClass returned = elementType(raw);
                    if (property || returned.getPackageName().equals(type.getPackageName())) {
                        leaves.add(returned);
                    }
                }
            }
        }
        model.addAll(leaves);
        return Set.copyOf(model);
    }

    private static JavaClass outermost(JavaClass c) {
        JavaClass at = c;
        while (at.getEnclosingClass().isPresent()) {
            at = at.getEnclosingClass().get();
        }
        return at;
    }

    /** What a {@code ConstraintValidator} validates, its second type argument. */
    private static Optional<JavaType> validatedType(JavaClass c) {
        for (JavaType type : c.getInterfaces()) {
            if (type.toErasure().isEquivalentTo(ConstraintValidator.class)
                    && type instanceof JavaParameterizedType parameterized
                    && parameterized.getActualTypeArguments().size() == 2) {
                return Optional.of(parameterized.getActualTypeArguments().get(1));
            }
        }
        return Optional.empty();
    }

    /** What a class's code uses: its calls and field accesses, its members' types, its supertypes; no annotations. */
    private static Set<JavaClass> codeDependencies(JavaClass c) {
        var targets = new HashSet<JavaClass>();
        c.getAccessesFromSelf().forEach(access -> targets.add(access.getTargetOwner()));
        c.getFields().forEach(field -> targets.add(field.getRawType()));
        for (JavaCodeUnit unit : c.getCodeUnits()) {
            targets.addAll(unit.getRawParameterTypes());
            targets.add(unit.getRawReturnType());
            unit.getReferencedClassObjects().forEach(literal -> targets.add(literal.getRawType()));
            unit.getInstanceofChecks().forEach(check -> targets.add(check.getRawType()));
        }
        c.getRawSuperclass().ifPresent(targets::add);
        targets.addAll(c.getRawInterfaces());
        return targets;
    }
}
