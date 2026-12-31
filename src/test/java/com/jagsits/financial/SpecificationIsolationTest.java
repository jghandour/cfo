package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.BASE;
import static com.jagsits.financial.RuleScopes.COMMON;
import static com.jagsits.financial.RuleScopes.SPECIFICATION;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.apache.commons.lang3.StringUtils.substringBefore;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The reference models (docs/testing.md) are written from the law, not the engine: nothing in a
 * {@code ..specification..} package depends on the application's code outside {@code common} (its value types and the
 * stored reference data: an exact ratio, a form's precision, a year's published amounts) but each model's
 * {@code *Engine} class, the one that maps its cases to the calculator's request and its response back; and no
 * specification uses another's, only {@code common.specification}.
 */
@Tag("rules")
class SpecificationIsolationTest {

    private static final String COMMON_SPECIFICATION = COMMON + ".specification";

    /** The application's shared types and stored reference data, which a model may use. */
    private static final String SHARED = COMMON + "..";

    private static final DescribedPredicate<JavaClass> ENGINE_ADAPTER = DescribedPredicate.describe(
            "a specification's *Engine class",
            c -> substringBefore(Strings.CS.removeStart(c.getName(), c.getPackageName() + "."), "$")
                    .endsWith("Engine"));

    private static final ArchRule SPECIFICATION_USES_ONLY_THE_LAW = noClasses()
            .that(resideInAPackage(SPECIFICATION).and(DescribedPredicate.not(ENGINE_ADAPTER)))
            .should()
            .dependOnClassesThat(resideInAPackage(BASE + "..")
                    .and(resideOutsideOfPackage(SPECIFICATION))
                    .and(resideOutsideOfPackage(SHARED)));

    private static final ArchRule SPECIFICATIONS_DO_NOT_USE_EACH_OTHER = classes()
            .that(resideInAPackage(SPECIFICATION).and(resideOutsideOfPackage(COMMON_SPECIFICATION + "..")))
            .should(new ArchCondition<>("not use another calculator's specification") {
                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                        String target = dependency.getTargetClass().getPackageName();
                        if (target.contains(".specification")
                                && !target.startsWith(COMMON_SPECIFICATION)
                                && !target.equals(item.getPackageName())) {
                            events.add(SimpleConditionEvent.violated(item, dependency.getDescription()));
                        }
                    }
                }
            });

    @Test
    void specificationUsesOnlyTheLaw() {
        SPECIFICATION_USES_ONLY_THE_LAW.check(ImportedClasses.tests());
    }

    @Test
    void specificationsDoNotUseEachOther() {
        SPECIFICATIONS_DO_NOT_USE_EACH_OTHER.check(ImportedClasses.tests());
    }
}
