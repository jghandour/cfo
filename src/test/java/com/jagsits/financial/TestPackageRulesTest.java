package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.APP;
import static com.jagsits.financial.RuleScopes.CALCULATOR_AND_ACCOUNTING_TEST_PACKAGES;
import static com.jagsits.financial.RuleScopes.CALCULATOR_TEST_PACKAGES;
import static com.jagsits.financial.RuleScopes.CALCULATOR_VERTICALS;
import static com.jagsits.financial.RuleScopes.PLANNING;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.jagsits.financial.app.CfoApplication;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The package rules over the test classes (docs/architecture.md, Package rules): a test lives in the package of what it
 * tests, so a calculator's tests, its reference models (the {@code specification} packages) among them, know no more of
 * the plan than the calculator does.
 */
@Tag("rules")
class TestPackageRulesTest {

    private static final ArchRule CALCULATORS_TESTS_DO_NOT_DEPEND_ON_PLANNING = noClasses()
            .that()
            .resideInAnyPackage(CALCULATOR_AND_ACCOUNTING_TEST_PACKAGES)
            .should()
            .dependOnClassesThat()
            .resideInAPackage(PLANNING + "..");

    /**
     * A calculator's tests may name {@link CfoApplication} for {@code @SpringBootTest(classes = CfoApplication.class)},
     * never any other {@code app} class (docs/code.md, Tests).
     */
    private static final ArchRule CALCULATORS_TESTS_DO_NOT_DEPEND_ON_APP = noClasses()
            .that()
            .resideInAnyPackage(CALCULATOR_AND_ACCOUNTING_TEST_PACKAGES)
            .should()
            .dependOnClassesThat(JavaClass.Predicates.resideInAPackage(APP + "..")
                    .and(DescribedPredicate.not(JavaClass.Predicates.equivalentTo(CfoApplication.class))));

    /**
     * Cross-calculator test helpers are only {@code *TestUtils} and {@code *TestDouble} (docs/code.md, Tests).
     */
    private static final ArchRule CROSS_CALCULATOR_TEST_IMPORTS_USE_ONLY_TEST_UTILS_OR_TEST_DOUBLE = classes()
            .that()
            .resideInAnyPackage(CALCULATOR_TEST_PACKAGES)
            .should(
                    new ArchCondition<>(
                            "depend on another calculator's test classes only via *TestUtils or *TestDouble") {
                        @Override
                        public void check(JavaClass origin, ConditionEvents events) {
                            var originVertical = calculatorVertical(origin.getPackageName());
                            if (originVertical == null) {
                                return;
                            }
                            var testClasses = ImportedClasses.tests();
                            for (var dependency : origin.getDirectDependenciesFromSelf()) {
                                var target = dependency.getTargetClass();
                                if (!testClasses.contain(target.getName())) {
                                    continue;
                                }
                                var targetVertical = calculatorVertical(target.getPackageName());
                                if (targetVertical == null || targetVertical.equals(originVertical)) {
                                    continue;
                                }
                                var topName = topLevelSimpleName(target);
                                if (!topName.endsWith("TestUtils") && !topName.endsWith("TestDouble")) {
                                    events.add(SimpleConditionEvent.violated(
                                            origin,
                                            origin.getName()
                                                    + " depends on "
                                                    + target.getName()
                                                    + " across calculator test packages"));
                                }
                            }
                        }
                    });

    /** JUnit 5 test classes are package-private, never {@code public}. */
    private static final ArchRule TEST_CLASSES_ARE_PACKAGE_PRIVATE = classes()
            .that()
            .areTopLevelClasses()
            .and()
            .haveSimpleNameEndingWith("Test")
            .should()
            .notBePublic();

    /**
     * A helper is named for what it helps ({@code <Thing>TestUtils}, {@code <Calculator>TestDouble}: docs/code.md,
     * Tests), so a class named {@code Test...} or {@code Stub...} is a test, or {@code common.testing}'s
     * {@code TestUtils} itself.
     */
    private static final ArchRule A_CLASS_NAMED_TEST_OR_STUB_IS_A_TEST = classes()
            .that()
            .areTopLevelClasses()
            .and()
            .haveNameMatching(".*\\.(Test|Stub)[^.]*")
            .should()
            .haveNameMatching(".*(Test|\\.TestUtils)");

    @Test
    void calculatorsTestsDoNotDependOnPlanning() {
        CALCULATORS_TESTS_DO_NOT_DEPEND_ON_PLANNING.check(ImportedClasses.tests());
    }

    @Test
    void calculatorsTestsDoNotDependOnApp() {
        CALCULATORS_TESTS_DO_NOT_DEPEND_ON_APP.check(ImportedClasses.tests());
    }

    @Test
    void crossCalculatorTestImportsUseOnlyTestUtilsOrTestDouble() {
        CROSS_CALCULATOR_TEST_IMPORTS_USE_ONLY_TEST_UTILS_OR_TEST_DOUBLE.check(ImportedClasses.tests());
    }

    @Test
    void testClassesArePackagePrivate() {
        TEST_CLASSES_ARE_PACKAGE_PRIVATE.check(ImportedClasses.tests());
    }

    @Test
    void aClassNamedTestOrStubIsATest() {
        A_CLASS_NAMED_TEST_OR_STUB_IS_A_TEST.check(ImportedClasses.tests());
    }

    private static String calculatorVertical(String packageName) {
        for (var vertical : CALCULATOR_VERTICALS) {
            if (RuleScopes.isInPackage(packageName, vertical)) {
                return vertical;
            }
        }
        return null;
    }

    private static String topLevelSimpleName(JavaClass type) {
        var current = type;
        while (current.getEnclosingClass().isPresent()) {
            current = current.getEnclosingClass().get();
        }
        return current.getSimpleName();
    }
}
