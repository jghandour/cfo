package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES;
import static com.jagsits.financial.RuleScopes.APP;
import static com.jagsits.financial.RuleScopes.BASE;
import static com.jagsits.financial.RuleScopes.COMMON;
import static com.jagsits.financial.RuleScopes.PLANNING;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.*;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static org.apache.commons.lang3.StringUtils.capitalize;
import static org.apache.commons.lang3.StringUtils.splitPreserveAllTokens;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.Units;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.TaxPayments;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.flow.MoneyFlow;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaPackage;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.valueextraction.ValueExtractor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.ConvertInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.IncrementInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LineNumber;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.MonitorInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.NopInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.classfile.instruction.ThrowInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.lang.runtime.SwitchBootstraps;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.MonthDay;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.NullUnmarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.util.ConcurrentLruCache;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * docs/code.md's coding standards (Spring, Nullability, Money and dates, the design rules) that the build can check.
 */
// Executed via archRules() using ImportedClasses so the bytecode graph is imported once per fork.
@SuppressWarnings("unused")
@Tag("rules")
class ConventionRulesTest {

    @TestFactory
    java.util.stream.Stream<DynamicTest> archRules() {
        return ImportedClasses.ruleTests(ConventionRulesTest.class, ImportedClasses::main);
    }

    private static final DescribedPredicate<JavaClass> WEB = DescribedPredicate.describe(
            "web classes",
            c -> c.isAnnotatedWith(RestController.class) || c.isAnnotatedWith(RestControllerAdvice.class));

    /**
     * Reference data finds its files on the classpath by pattern, through Spring's resource resolver. A class inside a
     * bean config (an anonymous WebMvcConfigurer) is the config's.
     */
    private static final DescribedPredicate<JavaClass> SPRING_USERS = simpleNameEndingWith("BeanConfig")
            .or(DescribedPredicate.describe(
                    "inside a bean config",
                    c -> c.getEnclosingClass()
                            .filter(e -> e.getSimpleName().endsWith("BeanConfig"))
                            .isPresent()))
            .or(WEB)
            .or(resideInAPackage(APP))
            .or(simpleName("DefaultReferenceData"))
            .as("bean configs, web classes, the application and reference data");

    private static ArchRule noBigDecimalFromABinaryFloatingPointRule() {
        return noClasses()
                .should()
                .callConstructorWhere(DescribedPredicate.describe(
                        "take a double or a float",
                        (JavaConstructorCall call) ->
                                call.getTarget().getOwner().isEquivalentTo(BigDecimal.class)
                                        && call.getTarget().getRawParameterTypes().stream()
                                                .anyMatch(t -> t.isEquivalentTo(double.class)
                                                        || t.isEquivalentTo(float.class))))
                .orShould()
                .callMethodWhere(DescribedPredicate.describe(
                        "be BigDecimal.valueOf(double)",
                        (JavaMethodCall call) -> call.getTarget().getOwner().isEquivalentTo(BigDecimal.class)
                                && call.getTarget().getName().equals("valueOf")
                                && call.getTarget().getRawParameterTypes().stream()
                                        .anyMatch(t -> t.isEquivalentTo(double.class))))
                .because("a double's binary expansion is not the decimal it was written as: use new BigDecimal(String)"
                        + " or BigDecimal.valueOf(long)");
    }

    static final ArchRule noBigDecimalFromABinaryFloatingPoint = noBigDecimalFromABinaryFloatingPointRule();

    /**
     * The rule below reads the test classes only (main classes are checked by the outer class), reusing
     * {@link ImportedClasses#tests()}.
     */
    @Nested
    @Tag("rules")
    @SuppressWarnings("unused")
    class InTests {

        @TestFactory
        java.util.stream.Stream<DynamicTest> archRules() {
            return ImportedClasses.ruleTests(InTests.class, ImportedClasses::tests);
        }

        static final ArchRule noBigDecimalFromABinaryFloatingPoint = noBigDecimalFromABinaryFloatingPointRule();

        /**
         * An import of the classes is a few hundred MB, and one a test class ran a fork out of its heap
         * (docs/performance.md): a test reads {@link ImportedClasses}' shared import.
         */
        static final ArchRule theClassesAreImportedOnce = noClasses()
                .that()
                .doNotHaveFullyQualifiedName(ImportedClasses.class.getName())
                .should()
                .callConstructor(ClassFileImporter.class)
                .because("a test reads ImportedClasses' shared import, never its own");

        static final ArchRule noSystemClock = noSystemClockRule(false);

        static final ArchRule noSingularBuilders = ConventionRulesTest.noSingularBuilders;
    }

    /**
     * Lombok's {@code @Getter(AccessLevel.NONE)} is source-retained, so the effect is tested: a class Jackson reads
     * through its builder ({@code @Jacksonized}) whose builder takes a property the class has no getter for is
     * written without it, and a request built by the projection and returned by the calculator-requests endpoint
     * loses it. Such a field carries {@code @JsonProperty}.
     */
    static final ArchRule readPropertiesAreWritten = classes()
            .that()
            .areAnnotatedWith(JsonDeserialize.class)
            .should(new ArchCondition<JavaClass>("be written with every property Jackson reads") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    Class<?> type = javaClass.reflect();
                    var builder = type.getAnnotation(JsonDeserialize.class).builder();
                    if (builder == Void.class) {
                        return;
                    }
                    for (var method : builder.getDeclaredMethods()) {
                        if (!Modifier.isPublic(method.getModifiers())
                                || method.getParameterCount() != 1
                                || method.isAnnotationPresent(JsonIgnore.class)) {
                            continue;
                        }
                        var field = fieldNamed(type, method.getName());
                        if (field != null
                                && !field.isAnnotationPresent(JsonProperty.class)
                                && !hasPublicGetter(type, field.getName())) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass,
                                    javaClass.getName() + " reads " + field.getName() + " but doesn't write it"));
                        }
                    }
                }
            });

    /**
     * Singular by not ending in s, but for an acronym ({@code oas}) and a word whose singular does ({@code stress},
     * {@code business}).
     */
    private static final Pattern SINGULAR_WORD = Pattern.compile("oas|stress|business|[a-z]+(?<!s)");

    /** A year or a field, method or component ending in Year; not a count per year ({@code paymentsPerYear}). */
    private static final String YEAR_NAME = "year|getYear|.*(?<!Per|In)Year";

    static final ArchRule noComponentScanning = noClasses()
            .should()
            .beAnnotatedWith(ComponentScan.class)
            .orShould()
            .beAnnotatedWith(SpringBootApplication.class)
            .orShould()
            .beAnnotatedWith(Component.class)
            .orShould()
            .beAnnotatedWith(Service.class)
            .orShould()
            .beAnnotatedWith(Repository.class);

    static final ArchRule aSerializerNeverLeavesAnAmountOut = noMethods()
            .that()
            .haveName("isEmpty")
            .and(DescribedPredicate.describe(
                    "take a SerializationContext first",
                    (JavaMethod m) -> !m.getRawParameterTypes().isEmpty()
                            && m.getRawParameterTypes().get(0).isEquivalentTo(SerializationContext.class)))
            .should(new ArchCondition<JavaMethod>("be declared") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    events.add(SimpleConditionEvent.satisfied(method, method.getFullName() + " leaves values out"));
                }
            })
            .because("every amount is written, a zero too, so the JSON says what is nil and what is absent"
                    + " (docs/api.md): a serializer's isEmpty would leave one out")
            .allowEmptyShould(true);

    static final ArchRule aWorkingFigureIsNeverWritten = noFields()
            .that()
            .areDeclaredInClassesThat(DescribedPredicate.describe(
                    "are a request or a response, or nested in one", ConventionRulesTest::requestOrResponse))
            .should()
            .haveRawType(WorkingMoney.class)
            .because("a formula's working figure is never written: a line shows it as Money at its precision"
                    + " (WorkingMoney's serializer refuses it)")
            .allowEmptyShould(true);

    static final ArchRule noWorkingFigureInACalculatorsSignature = methods()
            .that()
            .arePublic()
            .and()
            .areDeclaredInClassesThat(DescribedPredicate.describe(
                    "are a *Calculator interface, a controller or the MCP server's", ConventionRulesTest::publicFace))
            .should(new ArchCondition<JavaMethod>("not take or give a WorkingMoney") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    var involved =
                            new ArrayList<JavaClass>(method.getReturnType().getAllInvolvedRawTypes());
                    method.getParameterTypes().forEach(p -> involved.addAll(p.getAllInvolvedRawTypes()));
                    if (involved.stream().anyMatch(t -> t.isEquivalentTo(WorkingMoney.class))) {
                        events.add(SimpleConditionEvent.violated(method, method.getFullName() + " has a WorkingMoney"));
                    }
                }
            })
            .because(
                    "a working figure stays inside its formula: a calculator answers in Money at each line's precision");

    static final ArchRule aWorkingFigureLeavesOnlyByItsRounding = codeUnits()
            .that()
            .areDeclaredInClassesThat()
            .resideOutsideOfPackage(COMMON + "..")
            .should(notRead(WorkingMoney.class, false))
            .because("a working figure becomes money only where a line rounds it (toMoney), never through its amount");

    static final ArchRule amountsAreWorkedAndSharedAsMoney = codeUnits()
            .that()
            .areDeclaredInClassesThat()
            .resideOutsideOfPackage(COMMON + "..")
            .should(notRead(Money.class, true))
            .because("an amount is worked through Money, WorkingMoney and Ratio and weighed through"
                    + " Money.sharedAmongByFigures, never built from its amount; a method that reads it for something else"
                    + " says why (@ReadsTheAmount; docs/code.md, Money and dates)");

    /**
     * No call to, or reference to ({@code Money::amount}), {@code type}'s {@code amount()}, but in a method that says
     * why where {@code allowed}. A lambda's body is its method's: ArchUnit gives its accesses to the method it's in.
     */
    private static ArchCondition<JavaCodeUnit> notRead(Class<?> type, boolean allowed) {
        return new ArchCondition<>("not read a " + type.getSimpleName() + "'s amount()"
                + (allowed ? " unless it says why (@ReadsTheAmount)" : "")) {
            @Override
            public void check(JavaCodeUnit unit, ConditionEvents events) {
                if (allowed && unit.isAnnotatedWith(ReadsTheAmount.class)) {
                    return;
                }
                unit.getMethodCallsFromSelf().stream()
                        .filter(call -> call.getTargetOwner().isEquivalentTo(type)
                                && call.getName().equals("amount"))
                        .forEach(call -> events.add(SimpleConditionEvent.violated(call, call.getDescription())));
                unit.getMethodReferencesFromSelf().stream()
                        .filter(reference -> reference.getTargetOwner().isEquivalentTo(type)
                                && reference.getName().equals("amount"))
                        .forEach(reference ->
                                events.add(SimpleConditionEvent.violated(reference, reference.getDescription())));
            }
        };
    }

    private static boolean publicFace(JavaClass c) {
        return (c.isInterface() && c.getSimpleName().endsWith("Calculator"))
                || c.isAnnotatedWith(RestController.class)
                || c.getPackageName().equals(APP + ".mcp");
    }

    private static boolean requestOrResponse(JavaClass c) {
        if (RuleScopes.requestAndResponseModels(ImportedClasses.main()).contains(c)) {
            return true;
        }
        for (var k = Optional.of(c); k.isPresent(); k = k.get().getEnclosingClass()) {
            String name = k.get().getSimpleName();
            if (name.endsWith("Request")
                    || name.endsWith("Response")
                    || name.endsWith("Result")
                    || k.get().isAssignableTo(Warned.class)) {
                return true;
            }
        }
        return false;
    }

    static final ArchRule noJsonIncludeButTheMappers = noClasses()
            .that()
            .doNotBelongToAnyOf(Json.class)
            .should()
            .dependOnClassesThat(DescribedPredicate.describe(
                    "JsonInclude",
                    (JavaClass c) -> c.getName().startsWith("com.fasterxml.jackson.annotation.JsonInclude")))
            .because(
                    "what is written is one rule, common.Json's: nulls and empty collections, maps and strings are left"
                            + " out, every amount is written; a field's @JsonInclude would be a second (docs/api.md)");

    static final ArchRule onlyJsonSetsTheInclusion = noClasses()
            .that()
            .doNotBelongToAnyOf(Json.class)
            .should()
            .callMethodWhere(
                    DescribedPredicate.describe(
                            "set a mapper's property inclusion",
                            (JavaMethodCall call) ->
                                    call.getTarget().getOwner().getName().startsWith("tools.jackson.")
                                            && call.getTarget()
                                                    .getName()
                                                    .matches(
                                                            "(changeDefault|setDefault)PropertyInclusion|setSerializationInclusion"
                                                                    + "|setPropertyInclusion|withValueInclusion|withContentInclusion")))
            .because("what is written is one rule, common.Json's (docs/api.md)");

    static final ArchRule noFieldInjection = noMembers().should().beAnnotatedWith(Autowired.class);

    static final ArchRule planAmountsNameTheirTypes = fields().that()
            .haveRawType(PlanAmount.class)
            .and()
            .areDeclaredInClassesThat()
            .haveSimpleNameNotEndingWith("Builder")
            .should()
            .beAnnotatedWith(AllowedAmountTypes.class)
            .because("each field says which plan amount types it takes");

    static final ArchRule planAmountGettersTakeEveryAllowedType = fields().that()
            .areAnnotatedWith(AllowedAmountTypes.class)
            .should(new ArchCondition<>("be read through a getter whose type every allowed type is") {
                @Override
                public void check(JavaField field, ConditionEvents events) {
                    String name = capitalize(field.getName());
                    var owner = field.getOwner();
                    var read = owner.tryGetMethod("get" + name)
                            .map(JavaMethod::getReturnType)
                            .or(() -> owner.tryGetMethod("find" + name)
                                    .map(JavaMethod::getReturnType)
                                    .filter(JavaParameterizedType.class::isInstance)
                                    .map(type -> ((JavaParameterizedType) type)
                                            .getActualTypeArguments()
                                            .getFirst()));
                    if (read.isEmpty()) {
                        events.add(SimpleConditionEvent.violated(
                                field, field.getFullName() + " has no get" + name + " or find" + name));
                        return;
                    }
                    var type = read.get().toErasure().reflect();
                    for (var allowed :
                            field.getAnnotationOfType(AllowedAmountTypes.class).value()) {
                        if (!type.isAssignableFrom(allowed)) {
                            events.add(SimpleConditionEvent.violated(
                                    field,
                                    field.getFullName() + " allows " + allowed.getSimpleName() + ", which its getter's "
                                            + type.getSimpleName() + " isn't"));
                        }
                    }
                }
            })
            .because(
                    "once validated, the engine reads an amount as a type it is, so none reaches a call it can't answer");

    static final ArchRule configurationsAreBeanConfigs = classes()
            .that()
            .areAnnotatedWith(Configuration.class)
            .should()
            .bePublic()
            .andShould()
            .haveSimpleNameEndingWith("BeanConfig")
            .andShould(new ArchCondition<>("not proxy their bean methods") {
                @Override
                public void check(JavaClass config, ConditionEvents events) {
                    if (config.getAnnotationOfType(Configuration.class).proxyBeanMethods()) {
                        events.add(
                                SimpleConditionEvent.violated(config, config.getName() + " proxies its bean methods"));
                    }
                }
            });

    static final ArchRule beanConfigsAreConfigurations =
            classes().that().haveSimpleNameEndingWith("BeanConfig").should().beAnnotatedWith(Configuration.class);

    static final ArchRule onlyConfigsAndWebUseSpring = noClasses()
            .that(DescribedPredicate.not(SPRING_USERS))
            .should()
            .dependOnClassesThat(resideInAPackage("org.springframework..")
                    .and(DescribedPredicate.not(resideInAnyPackage(
                            "org.springframework.core.task..", "org.springframework.util.function.."))))
            .because(
                    "calculation code uses only Spring's concurrency utilities (its task executors, SingletonSupplier)");

    static final ArchRule cachesAreCaffeines = noClasses()
            .should()
            .dependOnClassesThat(belongToAnyOf(ConcurrentLruCache.class))
            .because("every cache is Caffeine's, bounded (docs/architecture.md, Calculators match CRA)");

    static final ArchRule cachesAreNamedCaches = fields().that()
            .haveRawType(assignableTo(Cache.class).or(assignableTo(RequestCache.class)))
            .should()
            .haveNameMatching("cache|CACHE|.+Cache|.+_CACHE")
            .because("a cache is found and told from state by its name (docs/code.md, Spring)");

    /**
     * Spring singleton beans (constructed by {@code @Bean} methods in {@code *BeanConfig} or web classes) must not
     * hold {@code static} mutable caches (they leak across Spring contexts) or unbounded {@code Map}-backed caches
     * (use bounded Caffeine {@link Cache}, docs/architecture.md, Caches).
     */
    @Test
    void springSingletonBeansHoldBoundedInstanceCachesOnly() {
        var classes = ImportedClasses.main();
        var beanClasses = new HashSet<JavaClass>();
        for (var javaClass : classes) {
            if (javaClass.isAnnotatedWith(RestController.class)
                    || javaClass.isAnnotatedWith(RestControllerAdvice.class)
                    || javaClass.isAnnotatedWith(Configuration.class)
                    || javaClass.getSimpleName().endsWith("BeanConfig")) {
                beanClasses.add(javaClass);
            }
            if (!javaClass.getSimpleName().endsWith("BeanConfig")) {
                continue;
            }
            for (var method : javaClass.getMethods()) {
                if (!method.isAnnotatedWith(Bean.class)) {
                    continue;
                }
                var ret = method.getRawReturnType();
                var retName = ret.getName();
                if (!ret.isInterface() && ret.getPackageName().startsWith(BASE + ".")) {
                    beanClasses.add(ret);
                }
                for (var call : method.getConstructorCallsFromSelf()) {
                    var target = call.getTargetOwner();
                    if (target.isAssignableTo(retName)) {
                        beanClasses.add(target);
                    }
                }
                for (var call : method.getMethodCallsFromSelf()) {
                    var targetRet = call.getTarget().getRawReturnType();
                    if (!targetRet.isInterface()
                            && targetRet.getPackageName().startsWith(BASE + ".")
                            && targetRet.isAssignableTo(retName)) {
                        beanClasses.add(targetRet);
                    }
                }
                for (var access : method.getFieldAccesses()) {
                    var fieldType = access.getTarget().getRawType();
                    if (!fieldType.isInterface()
                            && fieldType.getPackageName().startsWith(BASE + ".")
                            && fieldType.isAssignableTo(retName)) {
                        beanClasses.add(fieldType);
                    }
                }
            }
        }
        var cacheName = Pattern.compile("cache|CACHE|.+Cache|.+_CACHE");
        var violations = new TreeSet<String>();
        for (var bean : beanClasses) {
            for (var field : bean.getAllFields()) {
                if (field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                var raw = field.getRawType();
                boolean isCacheType = raw.isAssignableTo(Cache.class) || raw.isAssignableTo(RequestCache.class);
                boolean isNamedCache = cacheName.matcher(field.getName()).matches();
                boolean isStatic = field.getModifiers().contains(JavaModifier.STATIC);
                if (isStatic && (isCacheType || (isNamedCache && raw.isAssignableTo(Map.class)))) {
                    violations.add(bean.getName() + "." + field.getName()
                            + " is a static cache on a Spring singleton bean; make it an instance field");
                }
                if (isNamedCache && raw.isAssignableTo(Map.class)) {
                    violations.add(bean.getName() + "." + field.getName()
                            + " is an unbounded Map cache on a Spring singleton bean; use bounded Caffeine Cache");
                }
            }
        }
        assertThat(violations)
                .as("static or unbounded Map caches on Spring singleton beans")
                .isEmpty();
    }

    static final ArchRule webClassesArePackagePrivateWithNoInterface = classes()
            .that(WEB)
            .should()
            .notBePublic()
            .andShould(new ArchCondition<>("implement no interface") {
                @Override
                public void check(JavaClass web, ConditionEvents events) {
                    if (!web.getRawInterfaces().isEmpty()) {
                        events.add(SimpleConditionEvent.violated(web, web.getName() + " implements an interface"));
                    }
                }
            });

    /**
     * A posted calculation's response has typed warnings, among them the request's amounts the read moved to their
     * lines' precision (docs/api.md, Errors and warnings).
     */
    static final ArchRule postedResponsesCarryAmountsTaken = methods()
            .that()
            .areAnnotatedWith(PostMapping.class)
            .and()
            .areDeclaredInClassesThat(WEB)
            .should(new ArchCondition<>("return a Warned response") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    if (!method.getRawReturnType().isAssignableTo(Warned.class)) {
                        events.add(SimpleConditionEvent.violated(
                                method,
                                method.getFullName() + " returns "
                                        + method.getRawReturnType().getName()));
                    }
                }
            });

    /** The interface may be in another package: a shared package declares what an area implements. */
    static final ArchRule defaultsArePackagePrivateImplementationsOfTheirInterface = classes()
            .that()
            .haveSimpleNameStartingWith("Default")
            .and()
            .areTopLevelClasses()
            .should()
            .notBePublic()
            .andShould(new ArchCondition<>("implement the public interface they're named for") {
                @Override
                public void check(JavaClass implementation, ConditionEvents events) {
                    String name = Strings.CS.removeStart(implementation.getSimpleName(), "Default");
                    boolean implementsIt = implementation.getRawInterfaces().stream()
                            .anyMatch(i -> i.getSimpleName().equals(name)
                                    && i.getModifiers().contains(JavaModifier.PUBLIC));
                    if (!implementsIt
                            && electing(implementation.getPackage(), name).isEmpty()) {
                        events.add(SimpleConditionEvent.violated(
                                implementation,
                                implementation.getName() + " doesn't implement the public interface " + name));
                    }
                }
            });

    /**
     * Beans without logic are reference data (a file's class, an undated file, its tables by year, indexed or not, or a
     * record holding only those and the constants saying whose they are) or a calculator's tool, which describes it. A
     * province's strategy (it answers {@code province()}) has each province's rules as its implementation, no Default.
     */
    static final ArchRule beansWithLogicAreInterfacesWithADefault = methods()
            .that()
            .areAnnotatedWith(Bean.class)
            .should(
                    new ArchCondition<>(
                            "return a web class, reference data, or an interface with a Default implementation") {
                        @Override
                        public void check(JavaMethod method, ConditionEvents events) {
                            JavaClass bean = method.getRawReturnType();
                            if (!bean.getPackageName().startsWith(BASE)
                                    || WEB.test(bean)
                                    || isReferenceData(bean)
                                    || isProvincialStrategy(bean)
                                    || bean.isEquivalentTo(CalculatorTool.class)) {
                                return;
                            }
                            boolean hasDefault = bean.isInterface()
                                    && (bean.getAllSubclasses().stream()
                                                    .anyMatch(c ->
                                                            c.getSimpleName().equals("Default" + bean.getSimpleName()))
                                            || electing(bean.getPackage(), bean.getSimpleName())
                                                    .filter(e -> e.isAssignableTo(bean.getName()))
                                                    .isPresent());
                            if (!hasDefault) {
                                events.add(SimpleConditionEvent.violated(
                                        method,
                                        method.getFullName() + " returns " + bean.getName()
                                                + ", not an interface with a Default implementation"));
                            }
                        }
                    });

    /**
     * A calculator with elections (docs/architecture.md): its interface's implementation is {@code Electing<name>},
     * choosing them over the pure {@code Default<name>}, which takes the request with every election given and so
     * doesn't implement the interface.
     */
    private static Optional<JavaClass> electing(JavaPackage in, String name) {
        boolean pure = in.getClasses().stream().anyMatch(c -> c.getSimpleName().equals("Default" + name));
        return in.getClasses().stream()
                .filter(c -> pure && c.getSimpleName().equals("Electing" + name))
                .filter(c -> c.getRawInterfaces().stream()
                        .anyMatch(i -> i.getSimpleName().equals(name)))
                .findFirst();
    }

    private static boolean isProvincialStrategy(JavaClass type) {
        return type.isInterface()
                && type.getMethods().stream()
                        .anyMatch(m -> m.getName().equals("province")
                                && m.getParameters().isEmpty()
                                && m.getRawReturnType().isEquivalentTo(Province.class));
    }

    private static boolean isReferenceData(JavaClass type) {
        return type.isAssignableTo(ReferenceFile.class)
                || type.isAssignableTo(ByYear.class)
                || type.isAssignableTo(IndexedByYear.class)
                || type.isAssignableTo(IndexedByQuarter.class)
                || type.isAssignableTo(Undated.class)
                || type.isAssignableTo(ByProvince.class)
                || type.isAssignableTo(TablesUsed.class)
                || (type.isAssignableTo(Record.class)
                        && type.getFields().stream()
                                .filter(field -> !field.getModifiers().contains(JavaModifier.STATIC))
                                .allMatch(field -> isReferenceData(field.getRawType())
                                        || field.getRawType().isEnum()));
    }

    static final ArchRule packageNamesAreOneSingularWord = classes()
            .should(new ArchCondition<>("be in packages named by one singular word") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    for (String segment : splitPreserveAllTokens(
                            Strings.CS.removeStart(javaClass.getPackageName(), BASE + "."), '.')) {
                        if (!SINGULAR_WORD.matcher(segment).matches()) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass,
                                    javaClass.getPackageName() + " has a package not named by one singular word: "
                                            + segment));
                        }
                    }
                }
            });

    /** NullAway checks only what's marked (OnlyNullMarked), so an unmarked package would go unchecked. */
    static final ArchRule packagesAreNullMarked = classes().should(new ArchCondition<>("be in a @NullMarked package") {
        @Override
        public void check(JavaClass javaClass, ConditionEvents events) {
            if (!javaClass.getPackage().isAnnotatedWith(NullMarked.class)) {
                events.add(SimpleConditionEvent.violated(
                        javaClass, javaClass.getPackageName() + " has no @NullMarked package-info.java"));
            }
        }
    });

    static final ArchRule taxCalculatorsDoNotReadAccountTypes = noClasses()
            .that()
            .resideInAnyPackage(BASE + ".personal.tax..", BASE + ".corporate.tax..")
            .should()
            .dependOnClassesThat()
            .belongToAnyOf(AccountType.class);

    /**
     * docs/testing.md, A calculator, complete, (8): calculator formulas work in {@code WorkingMoney}, {@code Money},
     * {@code Rate}, {@code Factor}, {@code Ratio} or {@code BigDecimal}, never binary floating point.
     */
    static final ArchRule noFloatingPointInCalculators = classes()
            .that()
            .resideInAnyPackage(ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES)
            .should(new ArchCondition<>("use no double or float fields, parameters or return types") {
                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    for (JavaField field : item.getFields()) {
                        if (isFloatingPoint(field.getRawType())) {
                            events.add(SimpleConditionEvent.violated(
                                    field,
                                    field.getFullName() + " has floating-point type "
                                            + field.getRawType().getName()));
                        }
                    }
                    for (JavaMethod method : item.getMethods()) {
                        if (isFloatingPoint(method.getRawReturnType())) {
                            events.add(SimpleConditionEvent.violated(
                                    method,
                                    method.getFullName() + " returns "
                                            + method.getRawReturnType().getName()));
                        }
                        for (JavaClass param : method.getRawParameterTypes()) {
                            if (isFloatingPoint(param)) {
                                events.add(SimpleConditionEvent.violated(
                                        method, method.getFullName() + " takes " + param.getName()));
                            }
                        }
                    }
                }
            });

    private static boolean isFloatingPoint(JavaClass type) {
        return type.isEquivalentTo(double.class)
                || type.isEquivalentTo(Double.class)
                || type.isEquivalentTo(float.class)
                || type.isEquivalentTo(Float.class);
    }

    /**
     * docs/architecture.md, Caches: a calculator is a pure function of its request and the year's tables, with no
     * hidden per-thread state.
     */
    static final ArchRule noThreadLocalInCalculators = noFields()
            .that()
            .areDeclaredInClassesThat()
            .resideInAnyPackage(ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES)
            .should()
            .haveRawType(ThreadLocal.class);

    /**
     * The package-private parts a pure engine or calculator is built of, its work moved out of it: held to its rule as
     * the class itself (personal tax's, docs/architecture.md).
     */
    private static final Set<String> PARTS_OF_DEFAULT_CALCULATORS = Set.of(
            "com.jagsits.financial.personal.tax.Choosing",
            "com.jagsits.financial.personal.tax.SplitPensionReturns",
            "com.jagsits.financial.personal.tax.RightsOrThingsReturns",
            "com.jagsits.financial.personal.tax.SeparateReturnEntitlements",
            "com.jagsits.financial.personal.tax.SeparateReturnLimits",
            "com.jagsits.financial.personal.tax.CarryForwards",
            "com.jagsits.financial.personal.tax.ClaimRefusals",
            "com.jagsits.financial.personal.tax.LimitRefusals",
            "com.jagsits.financial.personal.tax.MarginalRateScan");

    /**
     * docs/testing.md, A calculator, complete, (9) and (10): a pure {@code Default*Calculator} or
     * {@code Default*Engine}, and the parts it is built of ({@link #PARTS_OF_DEFAULT_CALCULATORS}), choose nothing —
     * searches and election optimization live in {@code Electing*}.
     */
    static final ArchRule defaultCalculatorsDoNotSearchOrOptimize = noClasses()
            .that()
            .resideInAnyPackage(ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES)
            .and(DescribedPredicate.describe("a Default*Calculator or Default*Engine, or a part of one", c -> {
                String top = org.apache.commons.lang3.StringUtils.substringBefore(
                        Strings.CS.removeStart(c.getName(), c.getPackageName() + "."), "$");
                return (top.startsWith("Default") && (top.endsWith("Calculator") || top.endsWith("Engine")))
                        || PARTS_OF_DEFAULT_CALCULATORS.contains(c.getPackageName() + "." + top);
            }))
            .should()
            .dependOnClassesThat(DescribedPredicate.describe(
                    "an optimizing or search class",
                    c -> c.getSimpleName().startsWith("Electing")
                            || c.getSimpleName().endsWith("Search")
                            || c.isEquivalentTo(com.jagsits.financial.common.OptimizingCalculator.class)
                            || c.isEquivalentTo(com.jagsits.financial.common.solver.Optimum.class)
                            || c.isEquivalentTo(com.jagsits.financial.common.solver.Convex.class)));

    /**
     * docs/api.md, Policy names: every calculator's {@code *Policy} is a class or record holding one field per
     * election, never a bare top-level enum.
     */
    static final ArchRule policiesAreClassesWithElectionFields = classes()
            .that()
            .resideInAnyPackage(ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES)
            .and()
            .haveSimpleNameEndingWith("Policy")
            .and()
            .haveSimpleNameNotEndingWith("InsurancePolicy")
            .should(new ArchCondition<>("be a non-enum type with at least one enum field") {
                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    if (item.isEnum()) {
                        events.add(SimpleConditionEvent.violated(
                                item,
                                item.getName() + " is a bare enum, not a policy class with one field per election"));
                    } else if (item.getFields().stream()
                            .noneMatch(f -> f.getRawType().isEnum())) {
                        events.add(SimpleConditionEvent.violated(
                                item, item.getName() + " has no enum field for an election"));
                    }
                }
            });

    static final ArchRule noOptionalFields = noFields().should().haveRawType(Optional.class);

    static final ArchRule noOptionalParameters = noCodeUnits()
            .that()
            .doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should(new ArchCondition<>("take an Optional parameter") {
                @Override
                public void check(JavaCodeUnit codeUnit, ConditionEvents events) {
                    if (codeUnit.getRawParameterTypes().stream().anyMatch(t -> t.isEquivalentTo(Optional.class))) {
                        events.add(SimpleConditionEvent.satisfied(
                                codeUnit, codeUnit.getFullName() + " takes an Optional"));
                    }
                }
            });

    /** By name: bytecode can't tell a year from another int. */
    static final ArchRule yearFieldsAreYears = noFields()
            .that()
            .haveNameMatching(YEAR_NAME)
            .should()
            .haveRawType(int.class)
            .orShould()
            .haveRawType(Integer.class);

    static final ArchRule yearMethodsReturnYears = noMethods()
            .that()
            .haveNameMatching(YEAR_NAME)
            .should()
            .haveRawReturnType(int.class)
            .orShould()
            .haveRawReturnType(Integer.class);

    private static final Pattern YEAR_COLLECTION_NAME = Pattern.compile("year|years|.*(?<!Per|In)Years?");

    /** Calendar-year collections and maps use {@code java.time.Year}, never boxed {@code Integer}. */
    @Test
    void yearCollectionsUseYearNotInteger() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (javaClass.getSimpleName().endsWith("Builder")) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)
                        || !YEAR_COLLECTION_NAME.matcher(field.getName()).matches()) {
                    continue;
                }
                if (field.getType() instanceof JavaParameterizedType parameterized) {
                    var raw = field.getRawType();
                    var args = parameterized.getActualTypeArguments();
                    if ((raw.isAssignableTo(java.util.Collection.class) || raw.isAssignableTo(java.util.Map.class))
                            && !args.isEmpty()
                            && args.getFirst().toErasure().isEquivalentTo(Integer.class)) {
                        violations.add(javaClass.getName() + "." + field.getName() + " (" + raw.getSimpleName()
                                + "<Integer...>)");
                    }
                }
            }
        }
        assertThat(violations)
                .as("year collections or maps using Integer instead of java.time.Year")
                .isEmpty();
    }

    /** What a figure's source can be besides the planner's own: a figure is one of them, never two. */
    private static final List<Class<? extends java.lang.annotation.Annotation>> SOURCES_OTHER_THAN_PLANNER = List.of(
            Statute.class, FormLine.class, FormLineByJurisdiction.class, StatuteByJurisdiction.class, Given.class);

    /**
     * {@code @Planner} marks planner-chosen outputs, policies or heuristics — never a {@code *Request} input field
     * (use {@code @Given}, {@code @Statute} or {@code @FormLine}) and never combined with another source of the same
     * figure ({@code @Statute}, {@code @FormLine}, their by-jurisdiction forms or {@code @Given}) on the same field,
     * accessor or record component; {@code @Given} never appears on a {@code *Response} or {@code *Result} type or
     * combined with another source (docs/api.md, Shaped by the government's forms).
     */
    @Test
    void noInvalidPlannerOrGivenAnnotations() {
        JavaClasses classes = ImportedClasses.main();
        var requestTypes = RuleScopes.requestModels(classes);
        var responseTypes = RuleScopes.responseModels(classes);
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (javaClass.getSimpleName().endsWith("Builder")) {
                continue;
            }
            boolean isRequest = isRequestType(javaClass) || requestTypes.contains(javaClass);
            boolean isResponse = !isRequest && (isResponseType(javaClass) || responseTypes.contains(javaClass));
            try {
                var type = javaClass.reflect();
                var elements = new ArrayList<java.lang.reflect.AnnotatedElement>();
                for (var field : type.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                        elements.add(field);
                    }
                }
                for (var method : type.getDeclaredMethods()) {
                    if (method.getParameterCount() == 0 && !method.isSynthetic()) {
                        elements.add(method);
                    }
                }
                if (type.isRecord()) {
                    elements.addAll(List.of(type.getRecordComponents()));
                }
                for (var element : elements) {
                    var name = element instanceof java.lang.reflect.Member member
                            ? member.getName()
                            : ((java.lang.reflect.RecordComponent) element).getName();
                    if (element.isAnnotationPresent(Given.class)) {
                        if (isResponse) {
                            violations.add(javaClass.getName() + "." + name + " (@Given on response)");
                        }
                        for (var other : SOURCES_OTHER_THAN_PLANNER) {
                            if (other != Given.class && element.getAnnotationsByType(other).length > 0) {
                                violations.add("%s.%s (combines @Given and @%s)"
                                        .formatted(javaClass.getName(), name, other.getSimpleName()));
                            }
                        }
                    }
                    if (!element.isAnnotationPresent(Planner.class)) {
                        continue;
                    }
                    if (isRequest && !isOutputOnlyGetter(type, element, name)) {
                        violations.add(javaClass.getName() + "." + name + " (@Planner on request)");
                    }
                    for (var other : SOURCES_OTHER_THAN_PLANNER) {
                        if (element.getAnnotationsByType(other).length > 0) {
                            violations.add("%s.%s (combines @Planner and @%s)"
                                    .formatted(javaClass.getName(), name, other.getSimpleName()));
                        }
                    }
                }
            } catch (RuntimeException | LinkageError ignored) {
                // Synthetic or unreflectable class
            }
        }
        assertThat(violations).as("invalid @Planner or @Given annotations").isEmpty();
    }

    private static boolean isOutputOnlyGetter(Class<?> type, java.lang.reflect.AnnotatedElement element, String name) {
        if (!(element instanceof java.lang.reflect.Method)) {
            return false;
        }
        var ignore = type.getAnnotation(JsonIgnoreProperties.class);
        return ignore != null
                && ignore.allowGetters()
                && Arrays.asList(ignore.value()).contains(name);
    }

    private static boolean isRequestType(JavaClass c) {
        for (var k = Optional.of(c); k.isPresent(); k = k.get().getEnclosingClass()) {
            if (k.get().getSimpleName().endsWith("Request")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isResponseType(JavaClass c) {
        for (var k = Optional.of(c); k.isPresent(); k = k.get().getEnclosingClass()) {
            var name = k.get().getSimpleName();
            if (name.endsWith("Response") || name.endsWith("Result") || k.get().isAssignableTo(Warned.class)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The calculators' results that still carry the planner's own figures beside their form lines and statutes. A new
     * one is a choice made here: {@code @Planner} stays rare outside {@code planning} and {@code app}, and what a form
     * or statute defines never takes it. Remove a name when its last {@code @Planner} goes.
     */
    private static final Set<String> CALCULATORS_WITH_PLANNER_FIGURES = Set.of(
            "Convergence",
            "CorporateTax",
            "CorporateTaxResponse",
            "CppCalculator",
            "CppPensions",
            "CppYear",
            "Dividends",
            "GifiResponse",
            "HstComparison",
            "InstalmentCharges",
            "LandTransferTaxCalculator",
            "OasAmounts",
            "OasCalculator",
            "PassiveIncomePlanner",
            "PayrollCalculator",
            "PayrollDeductionCalculator",
            "PayrollDeductions",
            "PersonalTax",
            "PersonalTaxCalculator",
            "PersonalTaxEngine",
            "PersonalTaxResponse",
            "ProbateCalculator",
            "PropertyAtDeath",
            "RdtohRecovery",
            "ReassessmentChange",
            "ReconcileResponse",
            "RespCalculator",
            "RrspCalculator",
            "SalesTaxCredits",
            "SharesAtDeath",
            "Warning",
            "WindUpPaidOut");

    /** {@code @Planner} outside {@code planning} and {@code app} only in the types listed above. */
    @Test
    void plannerFiguresOutsidePlanningOnlyInListedCalculators() {
        JavaClasses classes = ImportedClasses.main();
        var found = new TreeSet<String>();
        for (var javaClass : classes) {
            var name = javaClass.getPackageName();
            if (RuleScopes.isInPackage(name, PLANNING) || RuleScopes.isInPackage(name, APP)) {
                continue;
            }
            var uses = javaClass.getFields().stream().anyMatch(f -> f.isAnnotatedWith(Planner.class))
                    || javaClass.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(Planner.class));
            if (uses) {
                var outer = javaClass;
                while (outer.getEnclosingClass().isPresent()) {
                    outer = outer.getEnclosingClass().get();
                }
                found.add(outer.getSimpleName());
            }
        }
        assertThat(found)
                .as("types outside planning with @Planner figures, listed in CALCULATORS_WITH_PLANNER_FIGURES")
                .isEqualTo(CALCULATORS_WITH_PLANNER_FIGURES);
    }

    /** No field or method repeats the exact same {@code @Statute(act, section)} annotation. */
    @Test
    void noDuplicateStatuteAnnotations() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (javaClass.getSimpleName().endsWith("Builder")) {
                continue;
            }
            try {
                Class<?> reflected = javaClass.reflect();
                for (var field : reflected.getDeclaredFields()) {
                    checkDuplicateStatutes(javaClass.getName() + "." + field.getName(), field, violations);
                }
                for (var method : reflected.getDeclaredMethods()) {
                    checkDuplicateStatutes(javaClass.getName() + "." + method.getName() + "()", method, violations);
                }
            } catch (RuntimeException | LinkageError ignored) {
                // Synthetic or unreflectable member
            }
        }
        assertThat(violations)
                .as("duplicate identical @Statute annotations on the same member")
                .isEmpty();
    }

    private static void checkDuplicateStatutes(
            String label, java.lang.reflect.AnnotatedElement element, Set<String> violations) {
        var seen = new HashSet<String>();
        for (var statute : element.getAnnotationsByType(Statute.class)) {
            var key = statute.act() + ":" + statute.section();
            if (!seen.add(key)) {
                violations.add(label + " duplicates @Statute(" + statute.act() + ", \"" + statute.section() + "\")");
            }
        }
    }

    /**
     * Statutory dollar figures belong in reference tables ({@code *Rules}), never as {@code static final Money}
     * constants above $1 in {@code planning} (outside {@code planning.optimization} search steps).
     */
    @Test
    void noHardcodedStatutoryMoneyConstantsInPlanning() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        var oneDollar = Money.of(1);
        for (var javaClass : classes) {
            var pkg = javaClass.getPackageName();
            if (!pkg.startsWith(PLANNING) || pkg.startsWith(PLANNING + ".optimization")) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (!field.getModifiers().contains(JavaModifier.STATIC)
                        || !field.getModifiers().contains(JavaModifier.FINAL)
                        || !field.getRawType().isEquivalentTo(Money.class)) {
                    continue;
                }
                try {
                    var reflected = field.reflect();
                    reflected.setAccessible(true);
                    if (reflected.get(null) instanceof Money money
                            && money.abs().isGreaterThan(oneDollar)) {
                        violations.add(javaClass.getName() + "." + field.getName() + " = " + money);
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Unreadable constant
                }
            }
        }
        assertThat(violations)
                .as("hardcoded Money constants > $1 in planning (read from reference rules instead)")
                .isEmpty();
    }

    /**
     * Multi-branch classification over sealed {@code Account} subtypes uses an exhaustive pattern {@code switch},
     * never chained {@code if / else if (account instanceof ...)} checks that silently misclassify new subtypes
     * (outside request validation).
     */
    @Test
    void sealedAccountClassificationsUseExhaustiveSwitch() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            var pkg = javaClass.getPackageName();
            if (!pkg.startsWith(PLANNING) || pkg.endsWith(".validation")) {
                continue;
            }
            for (var method : javaClass.getMethods()) {
                if (method.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                var accountSubtypes = method.getInstanceofChecks().stream()
                        .map(check -> check.getRawType())
                        .filter(t -> t.isAssignableTo(Account.class) && !t.isEquivalentTo(Account.class))
                        .map(JavaClass::getSimpleName)
                        .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
                if (accountSubtypes.size() >= 2) {
                    violations.add(method.getFullName() + " checks instanceof on " + accountSubtypes);
                }
            }
        }
        assertThat(violations)
                .as(
                        "planning methods classifying sealed Account subtypes with multiple instanceof checks instead of switch")
                .isEmpty();
    }

    /**
     * When {@code planning} invokes a calculator whose response type receives domain/solver warnings (i.e., its
     * builder's {@code warnings(...)} is populated outside the response class's own {@code builder()} /
     * {@code withAmountsTaken()}), the calling package must read {@code warnings()} on that response type.
     */
    @Test
    void planningReadsCalculatorWarnings() {
        JavaClasses classes = ImportedClasses.main();
        var warningEmittingResponses = new HashSet<String>();
        for (var javaClass : classes) {
            if (!RuleScopes.isInCalculatorArea(javaClass)) {
                continue;
            }
            for (var call : javaClass.getMethodCallsFromSelf()) {
                var builder = call.getTargetOwner();
                if (!call.getName().equals("warnings")
                        || !builder.getSimpleName().endsWith("Builder")
                        || builder.getEnclosingClass().isEmpty()) {
                    continue;
                }
                var dto = builder.getEnclosingClass().get();
                if (dto.isAssignableTo(Warned.class) && !javaClass.equals(dto)) {
                    warningEmittingResponses.add(dto.getName());
                }
            }
        }
        var warnedCallsByPackage = new java.util.TreeMap<String, Set<JavaClass>>();
        var warningsReadByPackage = new java.util.HashMap<String, Set<String>>();
        for (var javaClass : classes) {
            var pkg = javaClass.getPackageName();
            if (!pkg.startsWith(PLANNING)) {
                continue;
            }
            for (var call : javaClass.getMethodCallsFromSelf()) {
                var owner = call.getTargetOwner();
                var ret = call.getTarget().getRawReturnType();
                if (RuleScopes.isCalculatorInterface(owner) && warningEmittingResponses.contains(ret.getName())) {
                    warnedCallsByPackage
                            .computeIfAbsent(
                                    pkg, _ -> new TreeSet<>(java.util.Comparator.comparing(JavaClass::getName)))
                            .add(ret);
                }
                if (call.getName().equals("warnings") || call.getName().equals("getWarnings")) {
                    warningsReadByPackage
                            .computeIfAbsent(pkg, _ -> new HashSet<>())
                            .add(owner.getName());
                }
            }
        }
        var violations = new TreeSet<String>();
        for (var entry : warnedCallsByPackage.entrySet()) {
            var pkg = entry.getKey();
            var read = warningsReadByPackage.getOrDefault(pkg, Set.of());
            for (var responseType : entry.getValue()) {
                boolean readDirectly = read.contains(responseType.getName()) || read.contains(Warned.class.getName());
                if (!readDirectly) {
                    violations.add(pkg + " invokes calculator returning " + responseType.getName()
                            + " without reading warnings()");
                }
            }
        }
        assertThat(violations)
                .as("planning packages calling warning-emitting calculators without reading warnings()")
                .isEmpty();
    }

    /**
     * Methods past this many parameters are hard to read and invite silent argument swaps (same-typed amounts like
     * {@link Money} especially); a private helper class (holding the invariant inputs in its fields) or a context
     * record built by name holds them instead. Methods only (constructors and {@code @Bean} wiring methods are
     * excluded).
     */
    private static final int MAX_PARAMETERS = 6;

    static final ArchRule fewParameters = methods()
            .that()
            .doNotHaveModifier(JavaModifier.SYNTHETIC)
            .and()
            .areNotAnnotatedWith(Bean.class)
            .should(new ArchCondition<>("take at most " + MAX_PARAMETERS + " parameters") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    int count = method.getRawParameterTypes().size();
                    if (count > MAX_PARAMETERS) {
                        events.add(SimpleConditionEvent.violated(
                                method, method.getFullName() + " takes " + count + " parameters"));
                    }
                }
            });

    /**
     * A flow's kinds are its own package's to branch on (behaviour that differs by kind lives on the type): a pattern
     * switch compiles to an invokedynamic whose bootstrap arguments are its case labels, which bytecode keeps and
     * ArchUnit doesn't read, so the class file is read with the JDK's ClassFile API.
     */
    static final ArchRule flowSwitchesStayInTheirPackage = classes()
            .should(new ArchCondition<>("switch over no other package's flow kinds") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    for (var label : switchLabels(javaClass)) {
                        var labelled = load(label);
                        if (MoneyFlow.class.isAssignableFrom(labelled)
                                && !labelled.getPackageName().equals(javaClass.getPackageName())) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass, javaClass.getName() + " switches over " + labelled.getName()));
                        }
                    }
                }
            });

    static final ArchRule recordsHaveABuilder = classes()
            .that(DescribedPredicate.describe("are records", JavaClass::isRecord))
            .should(new ArchCondition<>("have Lombok's builder") {
                @Override
                public void check(JavaClass record, ConditionEvents events) {
                    boolean builder = record.getMethods().stream()
                            .anyMatch(m -> m.getName().equals("builder")
                                    && m.getModifiers().contains(JavaModifier.STATIC));
                    if (!builder) {
                        events.add(SimpleConditionEvent.violated(record, record.getName() + " has no @Builder"));
                    }
                }
            });

    /**
     * A record is built through its builder, components by name: its constructor is called only by its builder, its
     * {@code @With} copies and its own other constructors.
     */
    static final ArchRule recordsAreBuiltThroughTheirBuilder = classes()
            .that(DescribedPredicate.describe("are records", JavaClass::isRecord))
            .should(new ArchCondition<>("be built only through their builder") {
                @Override
                public void check(JavaClass record, ConditionEvents events) {
                    record.getConstructorCallsToSelf().stream()
                            .filter(call -> {
                                var origin = call.getOrigin();
                                var from = origin.getOwner();
                                boolean builder = from.getEnclosingClass()
                                                .filter(record::equals)
                                                .isPresent()
                                        && from.getSimpleName().endsWith("Builder");
                                boolean own = from.equals(record)
                                        && (origin.isConstructor() || origin.isAnnotatedWith(LOMBOK_GENERATED));
                                return !builder && !own;
                            })
                            .forEach(call -> events.add(SimpleConditionEvent.violated(
                                    record,
                                    call.getOrigin().getFullName() + " calls " + record.getName() + "'s constructor")));
                }
            });

    /**
     * A constructor that only assigns its parameters to final fields is Lombok's {@code @RequiredArgsConstructor}: in
     * its bytecode, after the superclass's no-argument constructor (an enum's, with its name and ordinal) and the
     * fields' initializers, nothing but each parameter loaded once and put in a final field of its own.
     */
    static final ArchRule assignOnlyConstructorsAreLombok = classes()
            .that(DescribedPredicate.describe("are not records", c -> !c.isRecord()))
            .should(new ArchCondition<>("write out no constructor that only assigns its parameters") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    var model = ClassFile.of().parse(bytes(javaClass));
                    for (var method : model.methods()) {
                        if (method.methodName().equalsString("<init>")
                                && !isLombokGenerated(method)
                                && isAssignOnly(method, javaClass)) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass,
                                    javaClass.getName()
                                            + method.methodTypeSymbol().displayDescriptor()
                                            + " only assigns its parameters"));
                        }
                    }
                }
            });

    private static final String LOMBOK_GENERATED = "lombok.Generated";

    private static boolean isLombokGenerated(MethodModel method) {
        return method.findAttribute(Attributes.runtimeInvisibleAnnotations()).stream()
                .flatMap(attribute -> attribute.annotations().stream())
                .anyMatch(annotation -> annotation.classSymbol().equals(ClassDesc.of(LOMBOK_GENERATED)));
    }

    private static boolean isAssignOnly(MethodModel constructor, JavaClass owner) {
        var type = constructor.methodTypeSymbol();
        // An enum's constructor takes its name and ordinal first, for Enum's.
        int synthetic = owner.isEnum() ? 2 : 0;
        int parameters = type.parameterCount() - synthetic;
        var code = constructor.code().orElse(null);
        if (parameters <= 0 || code == null) {
            return false;
        }
        // Each instruction with its source line: the fields' initializers, which javac puts after the superclass's
        // constructor, are on the fields' lines, above the constructor's.
        var instructions = new ArrayList<Instruction>();
        var lines = new ArrayList<Integer>();
        int line = 0;
        for (var element : code) {
            if (element instanceof LineNumber number) {
                line = number.line();
            } else if (element instanceof Instruction instruction) {
                instructions.add(instruction);
                lines.add(line);
            }
        }
        int at = 0;
        for (int local = 0; local <= synthetic; local++) {
            if (!(instructions.size() > at
                    && instructions.get(at++) instanceof LoadInstruction load
                    && load.slot() == slotOf(type, local))) {
                return false;
            }
        }
        if (!(instructions.size() > at
                && instructions.get(at) instanceof InvokeInstruction invoke
                && invoke.opcode() == Opcode.INVOKESPECIAL
                && invoke.name().equalsString("<init>")
                && !invoke.owner().asSymbol().equals(ClassDesc.of(owner.getName()))
                && invoke.typeSymbol().parameterCount() == synthetic)) {
            return false;
        }
        int constructorLine = lines.get(at++);
        var body = new ArrayList<Instruction>();
        for (; at < instructions.size(); at++) {
            if (lines.get(at) >= constructorLine) {
                body.add(instructions.get(at));
            }
        }
        Set<Integer> loaded = new HashSet<>();
        int i = 0;
        for (; i + 2 < body.size(); i += 3) {
            if (!(body.get(i) instanceof LoadInstruction self
                    && self.slot() == 0
                    && body.get(i + 1) instanceof LoadInstruction value
                    && value.slot() != 0
                    && loaded.add(value.slot())
                    && body.get(i + 2) instanceof FieldInstruction put
                    && put.opcode() == Opcode.PUTFIELD
                    && put.owner().asSymbol().equals(ClassDesc.of(owner.getName()))
                    && owner.tryGetField(put.name().stringValue())
                            .filter(field -> field.getModifiers().contains(JavaModifier.FINAL))
                            .isPresent())) {
                return false;
            }
        }
        return i == body.size() - 1 && body.get(i) instanceof ReturnInstruction && loaded.size() == parameters;
    }

    /** The local slot of {@code this} (0) or of a parameter (1 the first; a long or a double takes two). */
    private static int slotOf(MethodTypeDesc type, int local) {
        int slot = 0;
        for (int i = 0; i < local; i++) {
            var previous = i == 0 ? "this" : type.parameterType(i - 1).descriptorString();
            slot += previous.equals("J") || previous.equals("D") ? 2 : 1;
        }
        return slot;
    }

    private static byte[] bytes(JavaClass javaClass) {
        var source = javaClass.getSource().orElseThrow();
        try (var in = source.getUri().toURL().openStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Set<String> switchLabels(JavaClass javaClass) {
        byte[] bytes = bytes(javaClass);
        Set<String> labels = new LinkedHashSet<>();
        for (var method : ClassFile.of().parse(bytes).methods()) {
            method.code()
                    .ifPresent(code -> code.forEach(element -> {
                        if (element instanceof InvokeDynamicInstruction indy
                                && indy.bootstrapMethod().owner().equals(SWITCH_BOOTSTRAPS)
                                && indy.bootstrapMethod().methodName().equals("typeSwitch")) {
                            for (var argument : indy.bootstrapArgs()) {
                                if (argument instanceof ClassDesc type && type.isClassOrInterface()) {
                                    labels.add(type.descriptorString());
                                }
                            }
                        }
                    }));
        }
        return labels;
    }

    /**
     * Every Spring singleton bean (implementations of {@code @Bean} return types, plus web classes) is stateless: all
     * instance fields are {@code final} and never hold mutable JDK collections, maps, atomics, builders or
     * {@code ThreadLocal}s (outside approved bounded caches: Caffeine {@code Cache} and {@code RequestCache}).
     */
    @Test
    void springSingletonsAreStateless() {
        JavaClasses classes = ImportedClasses.main();
        var mutableTypes = Set.of(
                "java.util.HashMap",
                "java.util.LinkedHashMap",
                "java.util.TreeMap",
                "java.util.IdentityHashMap",
                "java.util.WeakHashMap",
                "java.util.EnumMap",
                "java.util.concurrent.ConcurrentHashMap",
                "java.util.concurrent.ConcurrentSkipListMap",
                "java.util.ArrayList",
                "java.util.LinkedList",
                "java.util.concurrent.CopyOnWriteArrayList",
                "java.util.HashSet",
                "java.util.LinkedHashSet",
                "java.util.TreeSet",
                "java.util.concurrent.ConcurrentSkipListSet",
                "java.util.ArrayDeque",
                "java.util.concurrent.ConcurrentLinkedQueue",
                "java.util.concurrent.atomic.AtomicBoolean",
                "java.util.concurrent.atomic.AtomicInteger",
                "java.util.concurrent.atomic.AtomicLong",
                "java.util.concurrent.atomic.AtomicReference",
                "java.util.concurrent.atomic.LongAdder",
                "java.lang.StringBuilder",
                "java.lang.StringBuffer",
                "java.lang.ThreadLocal");
        var beanReturnTypes = new HashSet<JavaClass>();
        for (var javaClass : classes) {
            if (javaClass.isAnnotatedWith(Configuration.class)) {
                for (var method : javaClass.getMethods()) {
                    if (method.isAnnotatedWith(Bean.class)) {
                        beanReturnTypes.add(method.getRawReturnType());
                    }
                }
            }
        }
        var singletons = new LinkedHashSet<JavaClass>();
        for (var javaClass : classes) {
            if (javaClass.isInterface()
                    || javaClass.isEnum()
                    || javaClass.isRecord()
                    || javaClass.getModifiers().contains(JavaModifier.ABSTRACT)
                    || isReferenceData(javaClass)) {
                continue;
            }
            boolean isBean = WEB.test(javaClass)
                    || beanReturnTypes.contains(javaClass)
                    || beanReturnTypes.stream()
                            .anyMatch(ret -> ret.isInterface() && javaClass.isAssignableTo(ret.getName()));
            if (isBean) {
                singletons.add(javaClass);
            }
        }
        var violations = new ArrayList<String>();
        for (var singleton : singletons) {
            for (var field : singleton.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                var type = field.getRawType();
                if (type.isAssignableTo(Cache.class) || type.isAssignableTo(RequestCache.class)) {
                    if (!field.getModifiers().contains(JavaModifier.FINAL)) {
                        violations.add(singleton.getName() + "." + field.getName() + " (non-final cache)");
                    }
                    continue;
                }
                if (!field.getModifiers().contains(JavaModifier.FINAL)) {
                    violations.add(singleton.getName() + "." + field.getName() + " (non-final)");
                }
                if (mutableTypes.contains(type.getName())) {
                    violations.add(
                            singleton.getName() + "." + field.getName() + " (mutable " + type.getSimpleName() + ")");
                }
            }
        }
        assertThat(violations)
                .as("Spring singletons must be stateless with final immutable fields")
                .isEmpty();
    }

    /**
     * Validators report violations through {@code common.validation.Violations} rather than calling
     * {@code buildConstraintViolationWithTemplate} directly (docs/code.md, Model).
     */
    @Test
    void validatorsUseViolations() {
        JavaClasses classes = ImportedClasses.main();
        var allowed = Set.of(COMMON + ".validation.Violations");
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (allowed.contains(javaClass.getName())) {
                continue;
            }
            boolean callsDirect = javaClass.getMethodCallsFromSelf().stream()
                    .anyMatch(call -> call.getTargetOwner().isEquivalentTo(ConstraintValidatorContext.class)
                            && call.getName().equals("buildConstraintViolationWithTemplate"));
            if (callsDirect) {
                violations.add(javaClass.getName());
            }
        }
        assertThat(violations)
                .as("validators calling buildConstraintViolationWithTemplate directly")
                .isEmpty();
    }

    /**
     * Defaulted non-null boolean flags on requests and model types are primitive {@code boolean}, never boxed
     * {@code @NotNull @Builder.Default Boolean} (required non-defaulted flags stay boxed so missing JSON values are
     * rejected by {@code @NotNull}; docs/code.md, Value classes).
     */
    @Test
    void notNullRequestBooleansArePrimitive() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (javaClass.getSimpleName().endsWith("Builder")) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)) {
                    continue;
                }
                boolean hasDefault = javaClass.getMethods().stream()
                        .anyMatch(m -> m.getName().equals("$default$" + field.getName()));
                if (hasDefault
                        && field.getRawType().isEquivalentTo(Boolean.class)
                        && field.isAnnotatedWith(NotNull.class)) {
                    violations.add(javaClass.getName() + "." + field.getName());
                }
            }
        }
        assertThat(violations)
                .as("@NotNull @Builder.Default boxed Boolean fields")
                .isEmpty();
    }

    /**
     * Statutory excess-tax due dates and registered-plan transaction dates belong in calculators and dated flows, never
     * hardcoded to December 31 / year-end in {@code planning} (docs/testing.md, Structural rules).
     */
    @Test
    void noHardcodedDecember31TaxPaymentDates() {
        JavaClasses classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            if (!javaClass.getPackageName().startsWith(PLANNING)
                    || javaClass.getSimpleName().equals("DefaultAccountConversions")) {
                continue;
            }
            boolean roomBook = javaClass.getSimpleName().endsWith("RoomBook")
                    || javaClass.getSimpleName().equals("RespBook");
            for (var method : javaClass.getMethods()) {
                if (method.getName().matches("pay.*ExcessTax")
                        || method.getName().equals("december31")) {
                    violations.add(javaClass.getName() + "." + method.getName());
                    continue;
                }
                if (!roomBook) {
                    continue;
                }
                boolean usesMonthDec = method.getFieldAccesses().stream()
                        .anyMatch(access -> access.getTargetOwner().isEquivalentTo(Month.class)
                                && access.getName().equals("DECEMBER"));
                boolean usesYearAtMonthEnd = method.getMethodCallsFromSelf().stream()
                                .anyMatch(call -> call.getTargetOwner().isEquivalentTo(YearMonth.class)
                                        && call.getName().equals("atEndOfMonth"))
                        && method.getMethodCallsFromSelf().stream()
                                .anyMatch(call -> call.getTargetOwner().isEquivalentTo(Year.class)
                                        && call.getName().equals("atMonth"));
                if (usesMonthDec || usesYearAtMonthEnd) {
                    violations.add(javaClass.getName() + "." + method.getName());
                }
            }
        }
        assertThat(violations)
                .as("planning excess-tax or room-book methods hardcoding December 31 / year-end")
                .isEmpty();
    }

    private static final Pattern YEAR_OF_LITERAL =
            Pattern.compile("\\bYear\\.of\\(\\s*(?!0\\s*\\)|9999\\s*\\))\\d+\\s*\\)");

    /** Main code writes out no hardcoded statutory year literals (e.g. {@code Year.of(2026)}). */
    @Test
    void noHardcodedYearLiteralsInMainCode() throws IOException {
        List<Path> javaFiles;
        try (var files = Files.walk(Path.of("src/main/java"))) {
            javaFiles = files.filter(f -> f.toString().endsWith(".java")).toList();
        }
        var violations = new TreeSet<String>();
        javaFiles.parallelStream()
                .flatMap(file -> {
                    try {
                        var text = Files.readString(file);
                        if (!text.contains("Year.of(")) {
                            return java.util.stream.Stream.empty();
                        }
                        var matcher = YEAR_OF_LITERAL.matcher(text);
                        var local = new ArrayList<String>();
                        while (matcher.find()) {
                            local.add(file.toString().replace('\\', '/') + ": " + matcher.group());
                        }
                        return local.stream();
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .forEachOrdered(violations::add);
        assertThat(violations)
                .as("hardcoded Year.of(...) literals in main code")
                .isEmpty();
    }

    private static final String DATE_TYPES = "(?:LocalDate|YearMonth|MonthDay|LocalDateTime)";
    private static final String LITERAL = "(?:\\d+|Month\\.[A-Z]+)";
    private static final Pattern DATE_OF_LITERALS =
            Pattern.compile("\\b" + DATE_TYPES + "\\.of\\(\\s*" + LITERAL + "(?:\\s*,\\s*" + LITERAL + ")*\\s*\\)");
    private static final Pattern DATE_PARSED_FROM_TEXT =
            Pattern.compile("\\b" + DATE_TYPES + "\\.parse\\(\\s*\"[^\"]*\"\\s*\\)");

    /** Each part {@link #defaultCalculatorsDoNotSearchOrOptimize} names is a class, so a renamed one isn't missed. */
    @Test
    void thePartsOfDefaultCalculatorsExist() {
        var missing = PARTS_OF_DEFAULT_CALCULATORS.stream()
                .filter(name -> {
                    try {
                        Class.forName(name, false, ConventionRulesTest.class.getClassLoader());
                        return false;
                    } catch (ClassNotFoundException e) {
                        return true;
                    }
                })
                .toList();
        assertThat(missing).isEmpty();
    }

    /** Money and dates: a date written out is text, `parse`; `of` is for values; main code writes out no date. */
    @Test
    void aDateWrittenOutIsTextAndMainCodeWritesOutNone() throws IOException {
        var found = new ArrayList<String>();
        for (var tree : List.of("src/main/java", "src/test/java")) {
            boolean main = tree.contains("main");
            List<Path> javaFiles;
            try (var files = Files.walk(Path.of(tree))) {
                javaFiles = files.filter(f -> f.toString().endsWith(".java")).toList();
            }
            javaFiles.parallelStream()
                    .flatMap(file -> {
                        try {
                            var text = Files.readString(file);
                            var local = new ArrayList<String>();
                            for (var pattern : List.of(DATE_OF_LITERALS, DATE_PARSED_FROM_TEXT)) {
                                if (pattern == DATE_PARSED_FROM_TEXT && !main) {
                                    continue;
                                }
                                var matcher = pattern.matcher(text);
                                while (matcher.find()) {
                                    local.add(file + ": " + matcher.group());
                                }
                            }
                            return local.stream();
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .sorted()
                    .forEachOrdered(found::add);
        }
        assertThat(found).as("dates written out as values, or in main code").isEmpty();
    }

    /** The figures a policy makes least or most (docs/api.md, Policy names). */
    private static final Set<String> OBJECTIVES =
            Set.of("LEAST_TAX", "MOST_TO_HEIRS", "MOST_TO_ESTATE", "MOST_TO_HOLDERS");

    /** A name the law gives an option, with its provision. */
    private static final Set<String> NAMED_BY_THE_LAW = Set.of(
            // ITA s. 157(1)(a)(ii) and (1.1)(a)(ii): option 2, the instalments of the first two on last year's tax.
            "FIRST_INSTALMENT_BASE");

    private static final Pattern STATED_RULE = Pattern.compile("ELECTED|NOT_ELECTED|IN_FULL|UP_TO_THE_[A-Z_]+"
            + "|MOST_THE_[A-Z_]+_CAN_USE|SHARE_OF_THE_[A-Z_]+|[A-Z_]+_FIRST|[A-Z_]+_ORDER|[A-Z_]+_WHERE_[A-Z_]+"
            + "|AS_THE_[A-Z_]+");

    private static boolean aPolicyName(String name) {
        return OBJECTIVES.contains(name)
                || NAMED_BY_THE_LAW.contains(name)
                || STATED_RULE.matcher(name).matches();
    }

    /**
     * Policy names (docs/api.md): every constant of every calculator's {@code *Policy} enum (or an enum
     * inside a {@code *Policy} class), and each name of {@code PensionSplitting}, is an objective or follows the stated
     * rules' grammar.
     */
    @Test
    void everyPolicyNameIsAnObjectiveOrFollowsTheGrammar() {
        var classes = ImportedClasses.main();
        var found = new ArrayList<String>();
        int checked = 0;
        for (var javaClass : classes) {
            if (!javaClass.isEnum() || javaClass.getPackageName().contains(".planning")) {
                continue;
            }
            boolean policy = false;
            for (var c = Optional.of(javaClass); c.isPresent(); c = c.get().getEnclosingClass()) {
                policy |= c.get().getSimpleName().endsWith("Policy");
            }
            if (!policy) {
                continue;
            }
            for (var constant : javaClass.getEnumConstants()) {
                checked++;
                if (!aPolicyName(constant.name())) {
                    found.add(javaClass.getName() + "." + constant.name());
                }
            }
        }
        var splitting = PensionSplitting.class;
        for (var type : splitting.getAnnotation(JsonSubTypes.class).value()) {
            checked++;
            if (!aPolicyName(type.name())) {
                found.add(splitting.getName() + " " + type.name());
            }
        }
        assertThat(checked).as("policy names checked").isGreaterThan(15);
        assertThat(found)
                .as("policy names that are neither an objective nor follow the grammar")
                .isEmpty();
    }

    /**
     * Every election has its field in its calculator's {@code *Policy} (docs/api.md, Policy names): each
     * enum nested in a {@code *Policy} class is the type of one of its fields.
     */
    @Test
    void everyPolicyEnumIsTheTypeOfAFieldOfItsPolicy() {
        var classes = ImportedClasses.main();
        var found = new ArrayList<String>();
        int checked = 0;
        for (var javaClass : classes) {
            if (!javaClass.isEnum() || javaClass.getPackageName().contains(".planning")) {
                continue;
            }
            var policy =
                    javaClass.getEnclosingClass().filter(c -> c.getSimpleName().endsWith("Policy"));
            if (policy.isEmpty()) {
                continue;
            }
            checked++;
            if (policy.get().getFields().stream().noneMatch(f -> f.getRawType().equals(javaClass))) {
                found.add(javaClass.getName());
            }
        }
        assertThat(checked).as("policy enums checked").isGreaterThan(5);
        assertThat(found).as("policy enums with no field in their policy").isEmpty();
    }

    /** Policy names: today's rule is named for what it does, never {@code CURRENT} or {@code OPTIMAL}. */
    @Test
    void noPolicyIsCalledCurrentOrOptimal() throws IOException {
        var found = new ArrayList<String>();
        var word = Pattern.compile("\\b(CURRENT|OPTIMAL)\\b");
        for (var tree : List.of("src/main/java", "src/main/resources/ui")) {
            List<Path> targetFiles;
            try (var files = Files.walk(Path.of(tree))) {
                targetFiles = files.filter(f -> f.toString().endsWith(".java")
                                || f.toString().endsWith(".js")
                                || f.toString().endsWith(".html"))
                        .toList();
            }
            targetFiles.parallelStream()
                    .flatMap(file -> {
                        try {
                            var text = Files.readString(file);
                            if (!text.contains("CURRENT") && !text.contains("OPTIMAL")) {
                                return java.util.stream.Stream.empty();
                            }
                            var matcher = word.matcher(text);
                            var local = new ArrayList<String>();
                            while (matcher.find()) {
                                local.add(file + ": " + matcher.group());
                            }
                            return local.stream();
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .sorted()
                    .forEachOrdered(found::add);
        }
        assertThat(found).as("CURRENT or OPTIMAL in main code").isEmpty();
    }

    private static final Set<String> CLOCK_TEMPORAL_TYPES = Set.of(
            LocalDate.class.getName(),
            LocalDateTime.class.getName(),
            LocalTime.class.getName(),
            Year.class.getName(),
            YearMonth.class.getName(),
            MonthDay.class.getName(),
            Instant.class.getName(),
            ZonedDateTime.class.getName(),
            OffsetDateTime.class.getName(),
            OffsetTime.class.getName());

    private static DescribedPredicate<JavaMethodCall> readsSystemClock() {
        return DescribedPredicate.describe(
                "read the system clock",
                (JavaMethodCall call) -> (CLOCK_TEMPORAL_TYPES.contains(
                                        call.getTarget().getOwner().getName())
                                && call.getName().equals("now")
                                && call.getTarget().getRawParameterTypes().stream()
                                        .noneMatch(t -> t.isEquivalentTo(Clock.class)))
                        || (call.getTarget().getOwner().isEquivalentTo(Clock.class)
                                && call.getName().startsWith("system")));
    }

    private static ArchRule noSystemClockRule(boolean allowCommonBeanConfig) {
        if (allowCommonBeanConfig) {
            return noClasses()
                    .that()
                    .doNotHaveFullyQualifiedName(CommonBeanConfig.class.getName())
                    .should()
                    .callMethodWhere(readsSystemClock())
                    .because("time comes from an injected Clock, never the system clock (docs/testing.md, Scenarios)");
        }
        return noClasses()
                .should()
                .callMethodWhere(readsSystemClock())
                .because("time comes from an injected Clock, never the system clock (docs/testing.md, Scenarios)");
    }

    /** Only {@link CommonBeanConfig} creates the system clock bean; all other code takes an injected {@link Clock}. */
    static final ArchRule noSystemClock = noSystemClockRule(true);

    /**
     * Reference files are read strictly through their constructors without {@code @Jacksonized}, and unknown fields are
     * rejected everywhere (docs/code.md, Reference data; docs/code.md, Model).
     */
    static final ArchRule referenceFilesAreReadStrictly = classes()
            .that()
            .areAssignableTo(ReferenceFile.class)
            .and()
            .areNotInterfaces()
            .should(new ArchCondition<>("use no @Jacksonized on the file or its nested reference types") {
                @Override
                public void check(JavaClass root, ConditionEvents events) {
                    var queue = new ArrayDeque<JavaClass>();
                    var seen = new HashSet<String>();
                    queue.add(root);
                    while (!queue.isEmpty()) {
                        var current = queue.removeFirst();
                        if (!seen.add(current.getName())
                                || !current.getPackageName().startsWith(BASE)) {
                            continue;
                        }
                        if (current.isAnnotatedWith(JsonDeserialize.class)) {
                            var builder = current.reflect()
                                    .getAnnotation(JsonDeserialize.class)
                                    .builder();
                            if (builder != Void.class) {
                                events.add(SimpleConditionEvent.violated(
                                        current,
                                        current.getName() + " is a ReferenceFile type annotated with @Jacksonized"));
                            }
                        }
                        for (var field : current.getAllFields()) {
                            if (field.getModifiers().contains(JavaModifier.STATIC)) {
                                continue;
                            }
                            for (var raw : field.getType().getAllInvolvedRawTypes()) {
                                queue.add(raw.getBaseComponentType());
                            }
                        }
                        if (current.equals(root)) {
                            for (var nested : root.getPackage().getClasses()) {
                                if (nested.getName().startsWith(root.getName() + "$")
                                        && !nested.getSimpleName().endsWith("Builder")) {
                                    queue.add(nested);
                                }
                            }
                        }
                    }
                }
            });

    static final ArchRule noIgnoreUnknownProperties = classes()
            .should(new ArchCondition<>("not ignore unknown JSON properties") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    var type = javaClass.reflect();
                    var onClass = type.getAnnotation(JsonIgnoreProperties.class);
                    if (onClass != null && onClass.ignoreUnknown()) {
                        events.add(SimpleConditionEvent.violated(
                                javaClass, javaClass.getName() + " has @JsonIgnoreProperties(ignoreUnknown = true)"));
                    }
                    for (var field : type.getDeclaredFields()) {
                        var onField = field.getAnnotation(JsonIgnoreProperties.class);
                        if (onField != null && onField.ignoreUnknown()) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass,
                                    javaClass.getName()
                                            + "."
                                            + field.getName()
                                            + " has @JsonIgnoreProperties(ignoreUnknown = true)"));
                        }
                    }
                    for (var method : type.getDeclaredMethods()) {
                        var onMethod = method.getAnnotation(JsonIgnoreProperties.class);
                        if (onMethod != null && onMethod.ignoreUnknown()) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass,
                                    javaClass.getName()
                                            + "."
                                            + method.getName()
                                            + "() has @JsonIgnoreProperties(ignoreUnknown = true)"));
                        }
                    }
                }
            });

    /** Only {@code IdResolution}, which runs on unvalidated input, may opt out of NullAway (docs/code.md). */
    static final ArchRule onlyIdResolutionIsNullUnmarked = classes()
            .that()
            .doNotHaveFullyQualifiedName(PLANNING + ".projection.IdResolution")
            .should(new ArchCondition<>("not be @NullUnmarked or have @NullUnmarked members") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    if (javaClass.isAnnotatedWith(NullUnmarked.class)) {
                        events.add(SimpleConditionEvent.violated(
                                javaClass, javaClass.getName() + " is annotated with @NullUnmarked"));
                    }
                    for (var member : javaClass.getMembers()) {
                        if (member.isAnnotatedWith(NullUnmarked.class)) {
                            events.add(SimpleConditionEvent.violated(
                                    member, member.getFullName() + " is annotated with @NullUnmarked"));
                        }
                    }
                }
            });

    /** Normalizers validate requests explicitly; controllers never use {@code @Valid} or {@code @Validated}. */
    static final ArchRule noValidOnControllers = classes()
            .that()
            .areAnnotatedWith(RestController.class)
            .should(new ArchCondition<>("not use @Valid or @Validated on the controller, its methods or parameters") {
                @Override
                public void check(JavaClass controller, ConditionEvents events) {
                    if (controller.isAnnotatedWith(Valid.class) || controller.isAnnotatedWith(Validated.class)) {
                        events.add(SimpleConditionEvent.violated(
                                controller, controller.getName() + " is annotated with @Valid/@Validated"));
                    }
                    for (var method : controller.getMethods()) {
                        if (method.isAnnotatedWith(Valid.class) || method.isAnnotatedWith(Validated.class)) {
                            events.add(SimpleConditionEvent.violated(
                                    method, method.getFullName() + " is annotated with @Valid/@Validated"));
                        }
                        for (var param : method.getParameters()) {
                            if (param.isAnnotatedWith(Valid.class) || param.isAnnotatedWith(Validated.class)) {
                                events.add(SimpleConditionEvent.violated(
                                        method,
                                        method.getFullName() + " parameter " + param.getIndex()
                                                + " is annotated with @Valid/@Validated"));
                            }
                        }
                    }
                }
            });

    /**
     * On a type Jackson reads or writes, a public zero-arg {@code get*()} that throws must be {@code @JsonIgnore}
     * (docs/code.md, Lookups).
     */
    static final ArchRule throwingGettersOnJsonTypesAreJsonIgnored = classes()
            .that()
            .areAnnotatedWith(JsonDeserialize.class)
            .or()
            .areAnnotatedWith(JsonTypeInfo.class)
            .or()
            .haveSimpleNameEndingWith("Response")
            .or()
            .haveSimpleNameEndingWith("Result")
            .should(new ArchCondition<>("annotate throwing public get*() methods with @JsonIgnore") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    if (javaClass.isInterface() || javaClass.getSimpleName().endsWith("Builder")) {
                        return;
                    }
                    var model = ClassFile.of().parse(bytes(javaClass));
                    for (var method : model.methods()) {
                        var name = method.methodName().stringValue();
                        if (!name.startsWith("get")
                                || name.length() <= 3
                                || method.methodTypeSymbol().parameterCount() != 0
                                || method.methodTypeSymbol().returnType().equals(ConstantDescs.CD_void)
                                || method.flags().has(AccessFlag.STATIC)
                                || !method.flags().has(AccessFlag.PUBLIC)
                                || isLombokGenerated(method)
                                || method.code().isEmpty()) {
                            continue;
                        }
                        boolean throwsDirectly = false;
                        for (var element : method.code().get()) {
                            if (element instanceof ThrowInstruction) {
                                throwsDirectly = true;
                                break;
                            }
                            if (element instanceof InvokeInstruction invoke
                                    && invoke.owner().asInternalName().equals("java/util/Optional")
                                    && invoke.name().equalsString("orElseThrow")) {
                                throwsDirectly = true;
                                break;
                            }
                        }
                        if (throwsDirectly && !hasJsonIgnoreInHierarchy(javaClass.reflect(), name)) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass, javaClass.getName() + "." + name + "() throws without @JsonIgnore"));
                        }
                    }
                }
            });

    /**
     * Polymorphic JSON types use {@code property = "_type"}, have no {@code defaultImpl}, declare an abstract
     * {@code toBuilder()} when built with {@code @SuperBuilder}, and {@code @JsonIgnore} {@code getType()}
     * (docs/code.md, Value classes).
     */
    static final ArchRule polymorphicTypesFollowJsonTypeInfoRules = classes()
            .that()
            .areAnnotatedWith(JsonTypeInfo.class)
            .should(new ArchCondition<>("follow @JsonTypeInfo conventions") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    var type = javaClass.reflect();
                    var info = type.getAnnotation(JsonTypeInfo.class);
                    if (!"_type".equals(info.property())) {
                        events.add(SimpleConditionEvent.violated(
                                javaClass,
                                javaClass.getName() + " @JsonTypeInfo property is '" + info.property()
                                        + "', expected '_type'"));
                    }
                    if (info.defaultImpl() != JsonTypeInfo.class) {
                        events.add(SimpleConditionEvent.violated(
                                javaClass,
                                javaClass.getName() + " sets @JsonTypeInfo defaultImpl=" + info.defaultImpl()));
                    }
                    try {
                        var getType = type.getDeclaredMethod("getType");
                        var ignore = getType.getAnnotation(JsonIgnore.class);
                        if (ignore == null || !ignore.value()) {
                            events.add(SimpleConditionEvent.violated(
                                    javaClass, javaClass.getName() + ".getType() is missing @JsonIgnore"));
                        }
                    } catch (NoSuchMethodException ignored) {
                        // Not all polymorphic types declare getType().
                    }
                    if (Modifier.isAbstract(type.getModifiers()) && !type.isInterface()) {
                        boolean hasSuperBuilder = Arrays.stream(type.getDeclaredClasses())
                                .anyMatch(c -> c.getSimpleName().endsWith("Builder"));
                        if (hasSuperBuilder) {
                            boolean hasToBuilder = Arrays.stream(type.getDeclaredMethods())
                                    .anyMatch(m -> m.getName().equals("toBuilder") && m.getParameterCount() == 0);
                            if (!hasToBuilder) {
                                events.add(SimpleConditionEvent.violated(
                                        javaClass,
                                        javaClass.getName() + " uses @SuperBuilder without declaring toBuilder()"));
                            }
                        }
                    }
                }
            });

    /** {@code @NotBlank} on an {@link Id} passes null, so a required id also carries {@code @NotNull}. */
    static final ArchRule notBlankIdsAreNotNull = fields().that()
            .haveRawType(JavaClass.Predicates.assignableTo(Id.class))
            .and()
            .areAnnotatedWith(NotBlank.class)
            .should(new ArchCondition<>("also carry @NotNull unless @Nullable") {
                @Override
                public void check(JavaField field, ConditionEvents events) {
                    var reflected = field.reflect();
                    boolean nullable = reflected.isAnnotationPresent(Nullable.class)
                            || reflected.getAnnotatedType().isAnnotationPresent(Nullable.class);
                    if (!nullable && !field.isAnnotatedWith(NotNull.class)) {
                        events.add(SimpleConditionEvent.violated(
                                field, field.getFullName() + " has @NotBlank without @NotNull"));
                    }
                }
            });

    /** Every Caffeine cache is bounded with {@code maximumSize} or {@code maximumWeight} (docs/architecture.md). */
    static final ArchRule caffeineCachesAreBounded = codeUnits()
            .should(new ArchCondition<>("bound every Caffeine cache with maximumSize or maximumWeight") {
                @Override
                public void check(JavaCodeUnit unit, ConditionEvents events) {
                    long builds = unit.getMethodCallsFromSelf().stream()
                            .filter(call -> call.getTargetOwner().isEquivalentTo(Caffeine.class)
                                    && call.getName().equals("newBuilder"))
                            .count();
                    if (builds == 0) {
                        return;
                    }
                    long bounded = unit.getMethodCallsFromSelf().stream()
                            .filter(call -> call.getTargetOwner().isEquivalentTo(Caffeine.class)
                                    && (call.getName().equals("maximumSize")
                                            || call.getName().equals("maximumWeight")))
                            .count();
                    if (bounded < builds) {
                        events.add(SimpleConditionEvent.violated(
                                unit, unit.getFullName() + " builds an unbounded Caffeine cache"));
                    }
                }
            });

    /**
     * {@code Electing*} implementations are package-private and, where a public interface of that name exists (all
     * electing calculators and engines), implement it.
     */
    static final ArchRule electingsArePackagePrivateImplementationsOfTheirInterface = classes()
            .that()
            .haveSimpleNameStartingWith("Electing")
            .and()
            .areTopLevelClasses()
            .should()
            .notBePublic()
            .andShould(new ArchCondition<>("implement the public interface they're named for") {
                @Override
                public void check(JavaClass implementation, ConditionEvents events) {
                    String name = Strings.CS.removeStart(implementation.getSimpleName(), "Electing");
                    boolean hasPublicInterface = implementation.getPackage().getClasses().stream()
                            .anyMatch(c -> c.isInterface()
                                    && c.getSimpleName().equals(name)
                                    && c.getModifiers().contains(JavaModifier.PUBLIC));
                    if (!hasPublicInterface) {
                        return;
                    }
                    boolean implementsIt = implementation.getRawInterfaces().stream()
                            .anyMatch(i -> i.getSimpleName().equals(name)
                                    && i.getModifiers().contains(JavaModifier.PUBLIC));
                    if (!implementsIt) {
                        events.add(SimpleConditionEvent.violated(
                                implementation,
                                implementation.getName() + " doesn't implement the public interface " + name));
                    }
                }
            });

    /** Value types register constraint validators via {@code META-INF/services}, never a {@link ValueExtractor}. */
    static final ArchRule noValueExtractors = noClasses().should().implement(ValueExtractor.class);

    /** Real values are derived via {@code Deflatable.deflate}, never parallel {@code *Real} amount fields. */
    static final ArchRule noParallelRealFields = fields().that()
            .haveRawType(JavaClass.Predicates.belongToAnyOf(Money.class, Rate.class, Factor.class))
            .should()
            .haveNameNotMatching(".*Real");

    /** Every custom {@code @Constraint} (except {@link PlanReference}) nests its validator inside the annotation. */
    static final ArchRule constraintsNestTheirValidator = classes()
            .that()
            .areAnnotations()
            .and()
            .areAnnotatedWith(Constraint.class)
            .and()
            .doNotHaveFullyQualifiedName(PlanReference.class.getName())
            .should(new ArchCondition<>("nest their ConstraintValidator inside the annotation") {
                @Override
                public void check(JavaClass annotation, ConditionEvents events) {
                    var constraint = annotation.reflect().getAnnotation(Constraint.class);
                    if (constraint.validatedBy().length == 0) {
                        events.add(SimpleConditionEvent.violated(
                                annotation, annotation.getName() + " has no validatedBy validator"));
                        return;
                    }
                    for (var validator : constraint.validatedBy()) {
                        if (validator.getEnclosingClass() != annotation.reflect()) {
                            events.add(SimpleConditionEvent.violated(
                                    annotation,
                                    annotation.getName() + " validator " + validator.getName()
                                            + " is not nested inside it"));
                        }
                    }
                }
            });

    /** {@code @Bean} methods in {@code *BeanConfig} classes are package-private, never {@code public}. */
    static final ArchRule beanMethodsAreNotPublic = methods()
            .that()
            .areAnnotatedWith(Bean.class)
            .and()
            .areDeclaredInClassesThat()
            .haveSimpleNameEndingWith("BeanConfig")
            .should()
            .notBePublic();

    /** Follow docs/code.md Utilities: no deprecated commons helpers or raw {@code String.toLowerCase/toUpperCase}. */
    static final ArchRule noBannedOrDeprecatedUtilityCalls = noClasses()
            .should()
            .callMethodWhere(DescribedPredicate.describe(
                    "call banned or deprecated utility methods",
                    (JavaMethodCall call) -> (call.getTargetOwner().isEquivalentTo(ObjectUtils.class)
                                    && (call.getName().equals("getIfNull")
                                            || call.getName().equals("defaultIfNull")))
                            || (call.getTargetOwner().isEquivalentTo(StringUtils.class)
                                    && (call.getName().equals("equals")
                                            || call.getName().equals("equalsIgnoreCase")))
                            || (call.getTargetOwner().isEquivalentTo(String.class)
                                    && (call.getName().equals("toLowerCase")
                                            || call.getName().equals("toUpperCase")))))
            .because("use Objects.requireNonNullElse, Strings.CS.equals, and StringUtils.lowerCase/upperCase");

    /** Main calculation code is deterministic and never writes directly to {@code System.out}/{@code System.err}. */
    static final ArchRule noNonDeterminismOrStdoutInMain = noClasses()
            .should()
            .callMethod(Math.class, "random")
            .orShould()
            .callConstructor(Random.class)
            .orShould()
            .dependOnClassesThat()
            .belongToAnyOf(ThreadLocalRandom.class)
            .orShould()
            .accessFieldWhere(DescribedPredicate.describe(
                    "access System.out or System.err",
                    (JavaFieldAccess access) -> access.getTargetOwner().isEquivalentTo(System.class)
                            && (access.getName().equals("out")
                                    || access.getName().equals("err"))));

    static final ArchRule noRandomUuidOutsideApp =
            noClasses().that().resideOutsideOfPackage(APP + "..").should().callMethod(UUID.class, "randomUUID");

    /** {@code find*()} returns {@link Optional}; {@code get*()} never does (docs/code.md, Lookups). */
    static final ArchRule gettersNeverReturnOptional =
            methods().that().haveNameMatching("get[A-Z].*").should().notHaveRawReturnType(Optional.class);

    /**
     * Lombok {@code @Singular} is forbidden (docs/code.md, Value classes): no generated builder exposes a zero-arg
     * {@code clear<Field>()} method for a collection or map field of its enclosing type.
     */
    static final ArchRule noSingularBuilders = classes()
            .that(DescribedPredicate.describe(
                    "are nested builders",
                    c -> c.getEnclosingClass().isPresent()
                            && c.getMethods().stream()
                                    .anyMatch(m -> m.getName().equals("build")
                                            && m.getRawParameterTypes().isEmpty())))
            .should(new ArchCondition<>("not have Lombok @Singular clear<Field>() methods") {
                @Override
                public void check(JavaClass builder, ConditionEvents events) {
                    var enclosing = builder.getEnclosingClass().orElse(null);
                    if (enclosing == null) {
                        return;
                    }
                    var colFields = new HashSet<String>();
                    for (var field : enclosing.getAllFields()) {
                        var raw = field.getRawType();
                        if (raw.isAssignableTo(Collection.class) || raw.isAssignableTo(Map.class)) {
                            colFields.add("clear" + capitalize(field.getName()));
                        }
                    }
                    for (var method : builder.getMethods()) {
                        if (method.getRawParameterTypes().isEmpty() && colFields.contains(method.getName())) {
                            events.add(SimpleConditionEvent.violated(
                                    method, method.getFullName() + " looks like a Lombok @Singular clear method"));
                        }
                    }
                }
            });

    /**
     * Non-record Lombok value/with/builder classes are only for types read from JSON (requests, polymorphic request
     * bases, and {@link ReferenceFile}s; docs/code.md, Value classes). Every internal value type is a record (checked
     * by {@link #recordsDefensivelyCopyCollections}).
     */
    static final ArchRule lombokValueClassesAreReadFromJson = classes()
            .should(new ArchCondition<>("only use Lombok @Value/@With/@Builder on JSON types") {
                private final Set<JavaClass> jsonTypes = new HashSet<>();

                @Override
                public void init(Collection<JavaClass> all) {
                    jsonTypes.clear();
                    var imported = Set.copyOf(all);
                    var queue = new ArrayDeque<JavaClass>();
                    for (var cls : all) {
                        if (cls.isAnnotatedWith(JsonDeserialize.class) || cls.isAssignableTo(ReferenceFile.class)) {
                            if (jsonTypes.add(cls)) {
                                queue.add(cls);
                            }
                        }
                    }
                    while (!queue.isEmpty()) {
                        var cur = queue.removeFirst();
                        for (var field : cur.getFields()) {
                            if (field.getModifiers().contains(JavaModifier.STATIC)
                                    || field.isAnnotatedWith(JsonIgnore.class)) {
                                continue;
                            }
                            for (var raw : field.getAllInvolvedRawTypes()) {
                                if (imported.contains(raw) && jsonTypes.add(raw)) {
                                    queue.add(raw);
                                }
                            }
                        }
                        cur.getRawSuperclass().filter(imported::contains).ifPresent(superclass -> {
                            if (jsonTypes.add(superclass)) {
                                queue.add(superclass);
                            }
                        });
                        if (cur.isAnnotatedWith(JsonTypeInfo.class) || cur.isAnnotatedWith(JsonSubTypes.class)) {
                            for (var sub : cur.getSubclasses()) {
                                if (imported.contains(sub) && jsonTypes.add(sub)) {
                                    queue.add(sub);
                                }
                            }
                        }
                    }
                }

                @Override
                public void check(JavaClass cls, ConditionEvents events) {
                    if (cls.isRecord() || cls.isInterface() || cls.isEnum() || cls.isAnnotatedWith(LOMBOK_GENERATED)) {
                        return;
                    }
                    boolean generatedWith = false;
                    boolean generatedBuilder = false;
                    boolean generatedEquals = false;
                    boolean generatedGetter = false;
                    for (var method : cls.getMethods()) {
                        if (!method.isAnnotatedWith(LOMBOK_GENERATED)) {
                            continue;
                        }
                        var name = method.getName();
                        var params = method.getRawParameterTypes();
                        if (name.startsWith("with")
                                && name.length() > 4
                                && Character.isUpperCase(name.charAt(4))
                                && params.size() == 1) {
                            generatedWith = true;
                        } else if ((name.equals("builder") || name.equals("toBuilder")) && params.isEmpty()) {
                            generatedBuilder = true;
                        } else if (name.equals("equals")
                                && params.size() == 1
                                && params.getFirst().isEquivalentTo(Object.class)) {
                            generatedEquals = true;
                        } else if (params.isEmpty()
                                && ((name.startsWith("get")
                                                && name.length() > 3
                                                && Character.isUpperCase(name.charAt(3)))
                                        || (name.startsWith("is")
                                                && name.length() > 2
                                                && Character.isUpperCase(name.charAt(2))))) {
                            generatedGetter = true;
                        }
                    }
                    if (!generatedWith && !generatedBuilder && !(generatedEquals && generatedGetter)) {
                        return;
                    }
                    if (jsonTypes.contains(cls)) {
                        return;
                    }
                    events.add(SimpleConditionEvent.violated(
                            cls,
                            cls.getName()
                                    + " uses Lombok @Value/@With/@Builder outside a JSON type; use a record instead"
                                    + " (docs/code.md, Value classes)"));
                }
            });

    private static final ClassDesc SHARED_MUTABLE = ClassDesc.of(SharedMutable.class.getName());

    /**
     * Every record defensively copies its collection and map components in its compact constructor (docs/code.md, Value
     * classes), unless a non-public, non-protected internal record component is explicitly marked {@link SharedMutable}
     * with a reason.
     */
    static final ArchRule recordsDefensivelyCopyCollections = classes()
            .that(DescribedPredicate.describe("are records", JavaClass::isRecord))
            .should(new ArchCondition<>("defensively copy collection and map components in their constructor") {
                @Override
                public void check(JavaClass record, ConditionEvents events) {
                    var model = ClassFile.of().parse(bytes(record));
                    var reflected = record.reflect();
                    var components = reflected.getRecordComponents();
                    var sharedReasons = new HashMap<String, String>();
                    model.findAttribute(Attributes.record()).ifPresent(attr -> {
                        for (var info : attr.components()) {
                            info.findAttribute(Attributes.runtimeInvisibleAnnotations())
                                    .ifPresent(anns -> {
                                        for (var ann : anns.annotations()) {
                                            if (ann.classSymbol().equals(SHARED_MUTABLE)) {
                                                String reason = ann.elements().stream()
                                                        .filter(e -> e.name().equalsString("value"))
                                                        .map(e -> e.value() instanceof AnnotationValue.OfString s
                                                                ? s.stringValue()
                                                                : "")
                                                        .findFirst()
                                                        .orElse("");
                                                sharedReasons.put(info.name().stringValue(), reason);
                                            }
                                        }
                                    });
                        }
                    });
                    var colComponents = new LinkedHashSet<String>();
                    var initialTaintedSlots = new BitSet();
                    int slot = 1;
                    for (var component : components) {
                        var compType = component.getType();
                        boolean isColOrMap =
                                Collection.class.isAssignableFrom(compType) || Map.class.isAssignableFrom(compType);
                        String sharedReason = sharedReasons.get(component.getName());
                        if (sharedReason != null) {
                            int mods = reflected.getModifiers();
                            if (Modifier.isPublic(mods) || Modifier.isProtected(mods)) {
                                events.add(SimpleConditionEvent.violated(
                                        record,
                                        record.getName() + "." + component.getName()
                                                + " uses @SharedMutable on a public or protected record"));
                            }
                            if (StringUtils.isBlank(sharedReason)) {
                                events.add(SimpleConditionEvent.violated(
                                        record,
                                        record.getName() + "." + component.getName()
                                                + " uses @SharedMutable without a reason"));
                            }
                            if (!isColOrMap) {
                                events.add(SimpleConditionEvent.violated(
                                        record,
                                        record.getName() + "." + component.getName()
                                                + " uses @SharedMutable on a non-collection component"));
                            }
                        } else if (isColOrMap) {
                            colComponents.add(component.getName());
                            initialTaintedSlots.set(slot);
                        }
                        slot += (compType == long.class || compType == double.class) ? 2 : 1;
                    }
                    if (colComponents.isEmpty()) {
                        return;
                    }
                    MethodModel canonical = null;
                    for (var method : model.methods()) {
                        if (method.methodName().equalsString("<init>")
                                && matchesComponentDescriptors(method.methodTypeSymbol(), components)
                                && method.code().isPresent()) {
                            canonical = method;
                            break;
                        }
                    }
                    if (canonical == null) {
                        events.add(SimpleConditionEvent.violated(
                                record, record.getName() + " has no canonical constructor"));
                        return;
                    }
                    var taintedFields = findUncopiedCollectionFields(
                            model.thisClass().asInternalName(),
                            canonical.code().get(),
                            initialTaintedSlots,
                            colComponents);
                    for (var fieldName : taintedFields) {
                        events.add(SimpleConditionEvent.violated(
                                record,
                                record.getName()
                                        + "."
                                        + fieldName
                                        + " stores a collection or map without defensive copying"));
                    }
                }
            });

    private static boolean matchesComponentDescriptors(
            MethodTypeDesc type, java.lang.reflect.RecordComponent[] components) {
        if (type.parameterCount() != components.length) {
            return false;
        }
        for (int i = 0; i < components.length; i++) {
            if (!type.parameterType(i)
                    .descriptorString()
                    .equals(components[i].getType().descriptorString())) {
                return false;
            }
        }
        return true;
    }

    /**
     * CFG-aware forward taint analysis over a record's canonical constructor: parameter slots holding checked
     * collections/maps start tainted; {@code Objects.requireNonNull*} and {@code Collections.unmodifiable*} propagate
     * taint from their argument; fresh allocations and copy factories produce untainted values; any {@code PUTFIELD}
     * storing a tainted value into a checked component is reported.
     */
    private static Set<String> findUncopiedCollectionFields(
            String ownerInternalName, CodeModel code, BitSet initialTaintedLocals, Set<String> checkedFields) {
        var instrs = new ArrayList<Instruction>();
        var labelToPc = new HashMap<Label, Integer>();
        var catches = new ArrayList<ExceptionCatch>();
        for (var element : code.elementList()) {
            if (element instanceof LabelTarget lt) {
                labelToPc.put(lt.label(), instrs.size());
            } else if (element instanceof Instruction ins) {
                instrs.add(ins);
            } else if (element instanceof ExceptionCatch ec) {
                catches.add(ec);
            }
        }
        int n = instrs.size();
        if (n == 0) {
            return Set.of();
        }
        int maxStack = code instanceof CodeAttribute ca ? Math.max(ca.maxStack() + 2, 16) : 64;
        var localsIn = new BitSet[n];
        var stackIn = new BitSet[n];
        var depthIn = new int[n];
        Arrays.fill(depthIn, -1);

        var worklist = new ArrayDeque<Integer>();
        localsIn[0] = (BitSet) initialTaintedLocals.clone();
        stackIn[0] = new BitSet();
        depthIn[0] = 0;
        worklist.add(0);

        var violations = new LinkedHashSet<String>();
        while (!worklist.isEmpty()) {
            int pc = worklist.removeFirst();
            var locals = (BitSet) localsIn[pc].clone();
            var stack = (BitSet) stackIn[pc].clone();
            int sp = depthIn[pc];
            var ins = instrs.get(pc);

            // Propagate local taint to any matching exception handler covering pc.
            for (var ec : catches) {
                Integer start = labelToPc.get(ec.tryStart());
                Integer end = labelToPc.get(ec.tryEnd());
                Integer handler = labelToPc.get(ec.handler());
                if (start != null && end != null && handler != null && pc >= start && pc < end && handler < n) {
                    var hStack = new BitSet();
                    mergeState(handler, locals, hStack, 1, localsIn, stackIn, depthIn, worklist);
                }
            }

            switch (ins) {
                case LoadInstruction li -> {
                    boolean t = li.typeKind() == TypeKind.REFERENCE && locals.get(li.slot());
                    sp = push(stack, sp, t, li.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case StoreInstruction si -> {
                    int size = si.typeKind().slotSize();
                    boolean t = si.typeKind() == TypeKind.REFERENCE && sp > 0 && stack.get(sp - 1);
                    sp = pop(stack, sp, size);
                    locals.set(si.slot(), t);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ConstantInstruction ci -> {
                    sp = push(stack, sp, false, ci.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case NewObjectInstruction _, NewPrimitiveArrayInstruction _, NewReferenceArrayInstruction _ -> {
                    if (ins instanceof NewPrimitiveArrayInstruction || ins instanceof NewReferenceArrayInstruction) {
                        sp = pop(stack, sp, 1);
                    }
                    sp = push(stack, sp, false, 1);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case NewMultiArrayInstruction nma -> {
                    sp = pop(stack, sp, nma.dimensions());
                    sp = push(stack, sp, false, 1);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case TypeCheckInstruction tc -> {
                    if (tc.opcode() == Opcode.INSTANCEOF) {
                        sp = pop(stack, sp, 1);
                        sp = push(stack, sp, false, 1);
                    }
                    // CHECKCAST preserves top-of-stack taint.
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case StackInstruction si -> {
                    sp = applyStackOp(si.opcode(), stack, sp, maxStack);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case FieldInstruction fi -> {
                    int fSize = descriptorSlotSize(fi.field().type().stringValue());
                    switch (fi.opcode()) {
                        case GETSTATIC -> sp = push(stack, sp, false, fSize);
                        case PUTSTATIC -> sp = pop(stack, sp, fSize);
                        case GETFIELD -> {
                            sp = pop(stack, sp, 1);
                            sp = push(stack, sp, false, fSize);
                        }
                        case PUTFIELD -> {
                            boolean valTainted = fSize == 1 && sp > 0 && stack.get(sp - 1);
                            sp = pop(stack, sp, fSize + 1);
                            if (valTainted
                                    && fi.owner().asInternalName().equals(ownerInternalName)
                                    && checkedFields.contains(fi.field().name().stringValue())) {
                                violations.add(fi.field().name().stringValue());
                            }
                        }
                        default -> {}
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case InvokeInstruction inv -> {
                    var desc = inv.typeSymbol();
                    int paramCount = desc.parameterCount();
                    int[] argSlots = new int[paramCount];
                    int totalArgSlots = 0;
                    for (int i = 0; i < paramCount; i++) {
                        argSlots[i] = descriptorSlotSize(desc.parameterType(i).descriptorString());
                        totalArgSlots += argSlots[i];
                    }
                    int firstArgBase = sp - totalArgSlots;
                    boolean arg0Tainted = paramCount >= 1 && firstArgBase >= 0 && stack.get(firstArgBase);
                    boolean arg1Tainted =
                            paramCount >= 2 && firstArgBase + argSlots[0] >= 0 && stack.get(firstArgBase + argSlots[0]);
                    int popSlots = totalArgSlots + (inv.opcode() == Opcode.INVOKESTATIC ? 0 : 1);
                    sp = pop(stack, sp, popSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        String owner = inv.owner().asInternalName();
                        String mName = inv.name().stringValue();
                        boolean retTainted = false;
                        if (owner.equals("java/util/Objects")
                                && (mName.equals("requireNonNull") || mName.equals("requireNonNullElseGet"))) {
                            retTainted = arg0Tainted;
                        } else if (owner.equals("java/util/Objects") && mName.equals("requireNonNullElse")) {
                            retTainted = arg0Tainted || arg1Tainted;
                        } else if (owner.equals("java/util/Collections") && mName.startsWith("unmodifiable")) {
                            retTainted = arg0Tainted;
                        }
                        sp = push(stack, sp, retTainted, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case InvokeDynamicInstruction indy -> {
                    var desc = indy.typeSymbol();
                    int totalArgSlots = 0;
                    for (int i = 0; i < desc.parameterCount(); i++) {
                        totalArgSlots +=
                                descriptorSlotSize(desc.parameterType(i).descriptorString());
                    }
                    sp = pop(stack, sp, totalArgSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        sp = push(stack, sp, false, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case BranchInstruction bi -> {
                    int popped = switch (bi.opcode()) {
                        case GOTO, GOTO_W -> 0;
                        case IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE, IF_ICMPGT, IF_ICMPLE, IF_ACMPEQ, IF_ACMPNE ->
                            2;
                        default -> 1;
                    };
                    sp = pop(stack, sp, popped);
                    Integer target = labelToPc.get(bi.target());
                    if (target != null && target < n) {
                        mergeState(target, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                    if (bi.opcode() != Opcode.GOTO && bi.opcode() != Opcode.GOTO_W && pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case LookupSwitchInstruction lsi -> {
                    sp = pop(stack, sp, 1);
                    Integer def = labelToPc.get(lsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeState(def, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                    for (var c : lsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeState(t, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                        }
                    }
                }
                case TableSwitchInstruction tsi -> {
                    sp = pop(stack, sp, 1);
                    Integer def = labelToPc.get(tsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeState(def, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                    for (var c : tsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeState(t, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                        }
                    }
                }
                case ArrayLoadInstruction ali -> {
                    sp = pop(stack, sp, 2);
                    sp = push(stack, sp, false, ali.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ArrayStoreInstruction asi -> {
                    sp = pop(stack, sp, 2 + asi.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case OperatorInstruction oi -> {
                    sp = applyOperator(oi, stack, sp);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ConvertInstruction ci -> {
                    sp = pop(stack, sp, ci.fromType().slotSize());
                    sp = push(stack, sp, false, ci.toType().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case MonitorInstruction _ -> {
                    sp = pop(stack, sp, 1);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case IncrementInstruction _, NopInstruction _ -> {
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ReturnInstruction _, ThrowInstruction _ -> {
                    // Terminal instruction.
                }
                default -> {
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
            }
        }
        return violations;
    }

    private static void mergeState(
            int target,
            BitSet locals,
            BitSet stack,
            int sp,
            BitSet[] localsIn,
            BitSet[] stackIn,
            int[] depthIn,
            ArrayDeque<Integer> worklist) {
        if (depthIn[target] == -1) {
            localsIn[target] = (BitSet) locals.clone();
            stackIn[target] = (BitSet) stack.clone();
            depthIn[target] = sp;
            worklist.add(target);
            return;
        }
        boolean changed = false;
        var prevLocals = localsIn[target];
        var nextLocals = (BitSet) prevLocals.clone();
        nextLocals.or(locals);
        if (!nextLocals.equals(prevLocals)) {
            localsIn[target] = nextLocals;
            changed = true;
        }
        var prevStack = stackIn[target];
        var nextStack = (BitSet) prevStack.clone();
        nextStack.or(stack);
        if (!nextStack.equals(prevStack)) {
            stackIn[target] = nextStack;
            changed = true;
        }
        if (changed) {
            worklist.add(target);
        }
    }

    private static int push(BitSet stack, int sp, boolean tainted, int slots) {
        for (int i = 0; i < slots; i++) {
            stack.set(sp + i, tainted && i == 0);
        }
        return sp + slots;
    }

    private static int pop(BitSet stack, int sp, int slots) {
        int next = Math.max(0, sp - slots);
        stack.clear(next, sp);
        return next;
    }

    private static int descriptorSlotSize(String descriptor) {
        return switch (descriptor) {
            case "V" -> 0;
            case "J", "D" -> 2;
            default -> 1;
        };
    }

    private static int applyStackOp(Opcode op, BitSet stack, int sp, int maxStack) {
        if (sp <= 0 || sp > maxStack) {
            return sp;
        }
        return switch (op) {
            case POP -> pop(stack, sp, 1);
            case POP2 -> pop(stack, sp, 2);
            case DUP -> {
                boolean top = stack.get(sp - 1);
                yield push(stack, sp, top, 1);
            }
            case DUP_X1 -> {
                if (sp < 2) yield sp;
                boolean v1 = stack.get(sp - 1);
                boolean v2 = stack.get(sp - 2);
                stack.set(sp, v1);
                stack.set(sp - 1, v2);
                stack.set(sp - 2, v1);
                yield sp + 1;
            }
            case DUP_X2 -> {
                if (sp < 3) yield sp;
                boolean v1 = stack.get(sp - 1);
                boolean v2 = stack.get(sp - 2);
                boolean v3 = stack.get(sp - 3);
                stack.set(sp, v1);
                stack.set(sp - 1, v2);
                stack.set(sp - 2, v3);
                stack.set(sp - 3, v1);
                yield sp + 1;
            }
            case DUP2 -> {
                if (sp < 2) yield sp;
                boolean v1 = stack.get(sp - 1);
                boolean v2 = stack.get(sp - 2);
                stack.set(sp, v2);
                stack.set(sp + 1, v1);
                yield sp + 2;
            }
            case DUP2_X1 -> {
                if (sp < 3) yield sp;
                boolean v1 = stack.get(sp - 1);
                boolean v2 = stack.get(sp - 2);
                boolean v3 = stack.get(sp - 3);
                stack.set(sp + 1, v1);
                stack.set(sp, v2);
                stack.set(sp - 1, v3);
                stack.set(sp - 2, v1);
                stack.set(sp - 3, v2);
                yield sp + 2;
            }
            case DUP2_X2 -> {
                if (sp < 4) yield sp;
                boolean v1 = stack.get(sp - 1);
                boolean v2 = stack.get(sp - 2);
                boolean v3 = stack.get(sp - 3);
                boolean v4 = stack.get(sp - 4);
                stack.set(sp + 1, v1);
                stack.set(sp, v2);
                stack.set(sp - 1, v3);
                stack.set(sp - 2, v4);
                stack.set(sp - 3, v1);
                stack.set(sp - 4, v2);
                yield sp + 2;
            }
            case SWAP -> {
                if (sp < 2) yield sp;
                boolean v1 = stack.get(sp - 1);
                boolean v2 = stack.get(sp - 2);
                stack.set(sp - 1, v2);
                stack.set(sp - 2, v1);
                yield sp;
            }
            default -> sp;
        };
    }

    private static int applyOperator(OperatorInstruction oi, BitSet stack, int sp) {
        int size = oi.typeKind().slotSize();
        return switch (oi.opcode()) {
            case INEG, LNEG, FNEG, DNEG -> {
                sp = pop(stack, sp, size);
                yield push(stack, sp, false, size);
            }
            case ARRAYLENGTH -> {
                sp = pop(stack, sp, 1);
                yield push(stack, sp, false, 1);
            }
            case LSHL, LSHR, LUSHR -> {
                sp = pop(stack, sp, 3);
                yield push(stack, sp, false, 2);
            }
            case LCMP, DCMPL, DCMPG -> {
                sp = pop(stack, sp, 4);
                yield push(stack, sp, false, 1);
            }
            case FCMPL, FCMPG -> {
                sp = pop(stack, sp, 2);
                yield push(stack, sp, false, 1);
            }
            default -> {
                sp = pop(stack, sp, size * 2);
                yield push(stack, sp, false, size);
            }
        };
    }

    private static boolean hasJsonIgnoreInHierarchy(Class<?> type, String methodName) {
        var queue = new ArrayDeque<Class<?>>();
        queue.add(type);
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            try {
                var method = current.getDeclaredMethod(methodName);
                var ignore = method.getAnnotation(JsonIgnore.class);
                if (ignore != null && ignore.value()) {
                    return true;
                }
            } catch (NoSuchMethodException ignored) {
                // Keep walking supertypes.
            }
            if (current.getSuperclass() != null) {
                queue.add(current.getSuperclass());
            }
            for (var iface : current.getInterfaces()) {
                queue.add(iface);
            }
        }
        return false;
    }

    private static java.lang.reflect.Field fieldNamed(Class<?> type, String name) {
        try {
            return type.getDeclaredField(name);
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    private static boolean hasPublicGetter(Class<?> type, String field) {
        var suffix = capitalize(field);
        return java.util.Arrays.stream(type.getMethods())
                .anyMatch(m -> m.getParameterCount() == 0
                        && (m.getName().equals("get" + suffix)
                                || m.getName().equals("is" + suffix)
                                || m.getName().equals(field)));
    }

    private static final ClassDesc SWITCH_BOOTSTRAPS = ClassDesc.of(SwitchBootstraps.class.getName());

    private static final ClassDesc STRING_CONCAT_FACTORY = ClassDesc.of("java.lang.invoke.StringConcatFactory");

    private static final ClassDesc LAMBDA_METAFACTORY = ClassDesc.of("java.lang.invoke.LambdaMetafactory");

    private static final String TABLES_USED_DESC =
            "L" + TablesUsed.class.getName().replace('.', '/') + ";";

    private static final String TABLES_USED_YEAR_DESC = "(Ljava/time/Year;)" + TABLES_USED_DESC;

    private static final String VIOLATIONS_INTERNAL = Violations.class.getName().replace('.', '/');

    private static final String VIOLATIONS_AT_DESC = "(Ljava/lang/String;[Ljava/lang/Object;)V";

    /**
     * Undated holiday/payment-calendar helpers whose tables are intentionally omitted from a calculator's
     * {@code tablesUsed(Year)} (verified e.g. by {@code HstRulesAndTablesTest}).
     */
    private static final Set<String> PAYMENT_DATE_TABLES =
            Set.of(TimeLimits.class.getName(), TaxPayments.class.getName(), BenefitPaymentDates.class.getName());

    /**
     * Every concrete {@link Calculator} (and concrete {@code Default*}/{@code Electing*} engine/calculator declaring
     * {@code tablesUsed(Year)}) must report every reference-data field, {@link Calculator} collaborator, and
     * table-bearing collaborator it holds when computing {@code tablesUsed(Year)} — either directly (including via
     * lambdas, helpers, or constructor-initialized {@link TablesUsed} fields) or transitively through a collaborator
     * called by {@code tablesUsed(Year)}.
     */
    @Test
    void calculatorsReportAllTablesUsed() {
        JavaClasses classes = ImportedClasses.main();
        var byInternalName = indexByInternalName(classes);
        var concreteImpls = indexConcreteImpls(classes);
        var classModels = new HashMap<String, ClassModel>();
        var violations = new TreeSet<String>();
        int checked = 0;
        for (var calc : classes) {
            if (calc.isInterface()
                    || calc.isEnum()
                    || calc.getModifiers().contains(JavaModifier.ABSTRACT)
                    || calc.getSimpleName().endsWith("Builder")) {
                continue;
            }
            boolean isCalc = calc.isAssignableTo(Calculator.class)
                    || ((calc.getSimpleName().startsWith("Default")
                                    || calc.getSimpleName().startsWith("Electing"))
                            && calc.getSimpleName().matches(".*(Calculator|Engine|Estimator|Planner)")
                            && declaresTablesUsedYear(calc));
            if (!isCalc) {
                continue;
            }
            checked++;
            var trace = traceTablesUsed(calc, byInternalName, concreteImpls, classModels);
            for (var field : calc.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                var raw = field.getRawType();
                if (raw.isAssignableTo(TablesUsed.class)) {
                    if (!trace.directFieldsRead().contains(field.getName())) {
                        violations.add(calc.getName() + "." + field.getName()
                                + " (TablesUsed) is not read by tablesUsed(Year)");
                    }
                    continue;
                }
                if (raw.isAssignableTo(Calculator.class)) {
                    if (!trace.directFieldsRead().contains(field.getName())
                            && !trace.collaboratorCoveredTypes().contains(raw.getName())) {
                        violations.add(calc.getName() + "." + field.getName() + " (" + raw.getSimpleName()
                                + ") is not reached by tablesUsed(Year)");
                    }
                    continue;
                }
                if (raw.isAssignableTo(ByProvince.class)) {
                    if (byProvinceCarriesTables(field)
                            && !trace.directFieldsRead().contains(field.getName())
                            && !trace.collaboratorCoveredTypes().contains(fieldTypeKey(field))) {
                        violations.add(calc.getName() + "." + field.getName() + " (" + fieldTypeKey(field)
                                + ") is not reached by tablesUsed(Year)");
                    }
                    continue;
                }
                if (raw.isRecord() && holdsTableTrackers(raw)) {
                    if (!trace.directFieldsRead().contains(field.getName())
                            && !trace.collaboratorCoveredTypes().contains(fieldTypeKey(field))) {
                        violations.add(calc.getName() + "." + field.getName() + " (" + fieldTypeKey(field)
                                + ") is not reached by tablesUsed(Year)");
                    } else {
                        checkRecordTableComponents(raw, calc.getName() + "." + field.getName(), trace, violations);
                    }
                    continue;
                }
                if (raw.isAssignableTo(ByYear.class)
                        || raw.isAssignableTo(IndexedByYear.class)
                        || raw.isAssignableTo(IndexedByQuarter.class)
                        || raw.isAssignableTo(Undated.class)) {
                    if (!trace.directFieldsRead().contains(field.getName())
                            && !trace.collaboratorCoveredTypes().contains(fieldTypeKey(field))) {
                        violations.add(calc.getName() + "." + field.getName() + " (" + fieldTypeKey(field)
                                + ") is not reached by tablesUsed(Year)");
                    }
                    continue;
                }
                if (raw.isAssignableTo(ReferenceFile.class)) {
                    if (!trace.reachedAnyTables()) {
                        violations.add(calc.getName() + "." + field.getName() + " (" + raw.getSimpleName()
                                + ") is held but tablesUsed(Year) reports no tables");
                    }
                    continue;
                }
                if (!PAYMENT_DATE_TABLES.contains(raw.getName()) && hasTablesUsedAccessor(raw)) {
                    if (!trace.directFieldsRead().contains(field.getName())
                            && !trace.collaboratorCoveredTypes().contains(raw.getName())
                            && !collaboratorTablesAlreadyCovered(
                                    raw, concreteImpls, trace.allCoveredTypes(), trace.invokedRecordComponents())) {
                        violations.add(calc.getName() + "." + field.getName() + " (" + raw.getSimpleName()
                                + ") is not reached by tablesUsed(Year)");
                    }
                }
            }
        }
        assertThat(checked).as("calculators checked for tablesUsed").isGreaterThan(25);
        assertThat(violations)
                .as("calculators holding reference data or table-bearing collaborators omitted from tablesUsed(Year)")
                .isEmpty();
    }

    private static Map<String, JavaClass> indexByInternalName(JavaClasses classes) {
        var byInternalName = new HashMap<String, JavaClass>();
        for (var javaClass : classes) {
            byInternalName.put(internalName(javaClass), javaClass);
        }
        return byInternalName;
    }

    private static Map<String, List<JavaClass>> indexConcreteImpls(JavaClasses classes) {
        var concreteImpls = new HashMap<String, List<JavaClass>>();
        for (var javaClass : classes) {
            if (javaClass.isInterface()
                    || javaClass.isEnum()
                    || javaClass.getModifiers().contains(JavaModifier.ABSTRACT)) {
                continue;
            }
            concreteImpls
                    .computeIfAbsent(internalName(javaClass), _ -> new ArrayList<>())
                    .add(javaClass);
            for (var iface : javaClass.getAllRawInterfaces()) {
                concreteImpls
                        .computeIfAbsent(internalName(iface), _ -> new ArrayList<>())
                        .add(javaClass);
            }
            for (var sup : javaClass.getAllRawSuperclasses()) {
                if (sup.getPackageName().startsWith(BASE)) {
                    concreteImpls
                            .computeIfAbsent(internalName(sup), _ -> new ArrayList<>())
                            .add(javaClass);
                }
            }
        }
        return concreteImpls;
    }

    private record TablesUsedTrace(
            Set<String> directFieldsRead,
            Set<String> rootCoveredTypes,
            Set<String> collaboratorCoveredTypes,
            Set<String> invokedRecordComponents,
            boolean reachedAnyTables) {
        Set<String> allCoveredTypes() {
            var all = new HashSet<>(rootCoveredTypes);
            all.addAll(collaboratorCoveredTypes);
            return all;
        }
    }

    private record MethodKey(String ownerInternal, String name, String descriptor) {}

    private sealed interface InitSource {
        record FieldRead(String fieldName) implements InitSource {}

        record RecordComponent(JavaClass recordType, String componentName) implements InitSource {}

        record TablesCall(JavaClass targetOwner, String methodName, String descriptor) implements InitSource {}
    }

    private static TablesUsedTrace traceTablesUsed(
            JavaClass root,
            Map<String, JavaClass> byInternalName,
            Map<String, List<JavaClass>> concreteImpls,
            Map<String, ClassModel> classModels) {
        var directFieldsRead = new HashSet<String>();
        var rootCoveredTypes = new HashSet<String>();
        var collaboratorCoveredTypes = new HashSet<String>();
        var invokedRecordComponents = new HashSet<String>();
        var readTablesUsedFieldsByOwner = new HashMap<String, Set<String>>();
        boolean reachedAnyTables = false;
        var visited = new HashSet<MethodKey>();
        var initMethods = new HashSet<MethodKey>();
        var queue = new ArrayDeque<MethodKey>();
        var start = new MethodKey(internalName(root), "tablesUsed", TABLES_USED_YEAR_DESC);
        visited.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            var owner = byInternalName.get(current.ownerInternal());
            if (owner == null) {
                continue;
            }
            var method = findMethodModel(owner, current.name(), current.descriptor(), classModels);
            if (method == null || method.code().isEmpty()) {
                continue;
            }
            String ownerInternal = internalName(owner);
            boolean isRoot = owner.equals(root);
            Set<String> targetCoveredTypes = isRoot ? rootCoveredTypes : collaboratorCoveredTypes;
            if (initMethods.contains(current)) {
                var readTablesFields = readTablesUsedFieldsByOwner.getOrDefault(ownerInternal, Set.of());
                var sinkSources =
                        traceTablesUsedInit(ownerInternal, method.code().get(), readTablesFields, byInternalName);
                for (var source : sinkSources) {
                    switch (source) {
                        case InitSource.FieldRead fr -> {
                            if (isRoot) {
                                directFieldsRead.add(fr.fieldName());
                            }
                            if (owner.isRecord()) {
                                invokedRecordComponents.add(owner.getName() + "." + fr.fieldName());
                            }
                            owner.tryGetField(fr.fieldName()).ifPresent(f -> recordFieldType(f, targetCoveredTypes));
                        }
                        case InitSource.RecordComponent rc -> {
                            invokedRecordComponents.add(rc.recordType().getName() + "." + rc.componentName());
                            rc.recordType()
                                    .tryGetField(rc.componentName())
                                    .ifPresent(f -> recordFieldType(f, targetCoveredTypes));
                        }
                        case InitSource.TablesCall tc -> {
                            reachedAnyTables = true;
                            var tOwner = tc.targetOwner();
                            String tOwnerInternal = internalName(tOwner);
                            if (tOwner.equals(owner)) {
                                enqueueMethod(
                                        new MethodKey(tOwnerInternal, tc.methodName(), tc.descriptor()),
                                        visited,
                                        queue);
                            } else {
                                recordCollaboratorType(tOwner, targetCoveredTypes);
                                for (var impl : concreteImpls.getOrDefault(tOwnerInternal, List.of())) {
                                    recordCollaboratorType(impl, targetCoveredTypes);
                                    enqueueMethod(
                                            new MethodKey(internalName(impl), tc.methodName(), tc.descriptor()),
                                            visited,
                                            queue);
                                }
                            }
                        }
                    }
                }
                continue;
            }
            for (var element : method.code().get().elementList()) {
                if (element instanceof FieldInstruction fi && fi.opcode() == Opcode.GETFIELD) {
                    if (!fi.owner().asInternalName().equals(ownerInternal)) {
                        continue;
                    }
                    String fName = fi.field().name().stringValue();
                    if (isRoot) {
                        directFieldsRead.add(fName);
                    }
                    if (owner.isRecord()) {
                        invokedRecordComponents.add(owner.getName() + "." + fName);
                    }
                    var field = owner.tryGetField(fName).orElse(null);
                    if (field != null) {
                        var raw = field.getRawType();
                        recordFieldType(field, targetCoveredTypes);
                        if (raw.isAssignableTo(TablesUsed.class)) {
                            reachedAnyTables = true;
                            if (readTablesUsedFieldsByOwner
                                    .computeIfAbsent(ownerInternal, _ -> new HashSet<>())
                                    .add(fName)) {
                                enqueueConstructorsAndFactories(owner, classModels, visited, initMethods, queue);
                            }
                        }
                    }
                } else if (element instanceof InvokeInstruction inv) {
                    String tOwnerInternal = inv.owner().asInternalName();
                    var tOwner = byInternalName.get(tOwnerInternal);
                    if (tOwner == null) {
                        continue;
                    }
                    String tName = inv.name().stringValue();
                    String tDesc = inv.typeSymbol().descriptorString();
                    if (tOwner.isRecord()
                            && inv.typeSymbol().parameterCount() == 0
                            && tOwner.tryGetField(tName).isPresent()) {
                        invokedRecordComponents.add(tOwner.getName() + "." + tName);
                        tOwner.tryGetField(tName).ifPresent(f -> recordFieldType(f, targetCoveredTypes));
                    }
                    if (tOwner.equals(owner)) {
                        enqueueMethod(new MethodKey(tOwnerInternal, tName, tDesc), visited, queue);
                    } else if (inv.typeSymbol().returnType().descriptorString().equals(TABLES_USED_DESC)) {
                        reachedAnyTables = true;
                        recordCollaboratorType(tOwner, targetCoveredTypes);
                        for (var impl : concreteImpls.getOrDefault(tOwnerInternal, List.of())) {
                            recordCollaboratorType(impl, targetCoveredTypes);
                            enqueueMethod(new MethodKey(internalName(impl), tName, tDesc), visited, queue);
                        }
                    }
                } else if (element instanceof InvokeDynamicInstruction indy) {
                    for (var arg : indy.bootstrapArgs()) {
                        if (!(arg instanceof DirectMethodHandleDesc dmh)) {
                            continue;
                        }
                        String tOwnerInternal = classDescInternalName(dmh.owner());
                        if (tOwnerInternal == null) {
                            continue;
                        }
                        var tOwner = byInternalName.get(tOwnerInternal);
                        if (tOwner == null) {
                            continue;
                        }
                        String tName = dmh.methodName();
                        String tDesc = dmh.lookupDescriptor();
                        if (tOwner.isRecord()
                                && tDesc.startsWith("()")
                                && tOwner.tryGetField(tName).isPresent()) {
                            invokedRecordComponents.add(tOwner.getName() + "." + tName);
                            tOwner.tryGetField(tName).ifPresent(f -> recordFieldType(f, targetCoveredTypes));
                        }
                        if (tOwner.equals(owner)) {
                            enqueueMethod(new MethodKey(tOwnerInternal, tName, tDesc), visited, queue);
                        } else if (tDesc.endsWith(")" + TABLES_USED_DESC)) {
                            reachedAnyTables = true;
                            recordCollaboratorType(tOwner, targetCoveredTypes);
                            for (var impl : concreteImpls.getOrDefault(tOwnerInternal, List.of())) {
                                recordCollaboratorType(impl, targetCoveredTypes);
                                enqueueMethod(new MethodKey(internalName(impl), tName, tDesc), visited, queue);
                            }
                        }
                    }
                }
            }
        }
        return new TablesUsedTrace(
                directFieldsRead,
                rootCoveredTypes,
                collaboratorCoveredTypes,
                invokedRecordComponents,
                reachedAnyTables);
    }

    /**
     * CFG-aware forward flow over a constructor or static factory of {@code ownerInternal}: collects only the
     * {@code GETFIELD} reads, record component accessors, and {@code TablesUsed}-returning calls whose values actually
     * flow into a {@code PUTFIELD} of a {@code TablesUsed} field read by {@code tablesUsed(Year)} (or into a
     * {@code TablesUsed} constructor argument in a static factory).
     */
    private static Set<InitSource> traceTablesUsedInit(
            String ownerInternal,
            CodeModel code,
            Set<String> readTablesUsedFields,
            Map<String, JavaClass> byInternalName) {
        var instrs = new ArrayList<Instruction>();
        var labelToPc = new HashMap<Label, Integer>();
        var catches = new ArrayList<ExceptionCatch>();
        for (var element : code.elementList()) {
            if (element instanceof LabelTarget lt) {
                labelToPc.put(lt.label(), instrs.size());
            } else if (element instanceof Instruction ins) {
                instrs.add(ins);
            } else if (element instanceof ExceptionCatch ec) {
                catches.add(ec);
            }
        }
        int n = instrs.size();
        if (n == 0) {
            return Set.of();
        }
        var localsIn = new ArrayList<@Nullable Map<Integer, Set<InitSource>>>(n);
        var stackIn = new ArrayList<@Nullable List<Set<InitSource>>>(n);
        for (int i = 0; i < n; i++) {
            localsIn.add(null);
            stackIn.add(null);
        }
        var worklist = new ArrayDeque<Integer>();
        localsIn.set(0, new HashMap<>());
        stackIn.set(0, new ArrayList<>());
        worklist.add(0);

        var sinkSources = new LinkedHashSet<InitSource>();
        while (!worklist.isEmpty()) {
            int pc = worklist.removeFirst();
            var entryLocals = localsIn.get(pc);
            var entryStack = stackIn.get(pc);
            if (entryLocals == null || entryStack == null) {
                continue;
            }
            var locals = new HashMap<>(entryLocals);
            var stack = new ArrayList<>(entryStack);
            var ins = instrs.get(pc);

            for (var ec : catches) {
                Integer start = labelToPc.get(ec.tryStart());
                Integer end = labelToPc.get(ec.tryEnd());
                Integer handler = labelToPc.get(ec.handler());
                if (start != null && end != null && handler != null && pc >= start && pc < end && handler < n) {
                    mergeSetState(handler, locals, List.of(Set.<InitSource>of()), localsIn, stackIn, worklist);
                }
            }

            switch (ins) {
                case LoadInstruction li -> {
                    var tags = locals.getOrDefault(li.slot(), Set.of());
                    pushSlotSet(stack, tags, li.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case StoreInstruction si -> {
                    int size = si.typeKind().slotSize();
                    var tags = size == 1 && !stack.isEmpty() ? stack.getLast() : Set.<InitSource>of();
                    popSlotSets(stack, size);
                    if (tags.isEmpty()) {
                        locals.remove(si.slot());
                    } else {
                        locals.put(si.slot(), tags);
                    }
                    if (size == 2) {
                        locals.remove(si.slot() + 1);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ConstantInstruction ci -> {
                    pushSlotSet(stack, Set.of(), ci.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case NewObjectInstruction _ -> {
                    pushSlotSet(stack, Set.of(), 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case NewPrimitiveArrayInstruction _, NewReferenceArrayInstruction _ -> {
                    popSlotSets(stack, 1);
                    pushSlotSet(stack, Set.of(), 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case NewMultiArrayInstruction nma -> {
                    popSlotSets(stack, nma.dimensions());
                    pushSlotSet(stack, Set.of(), 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case TypeCheckInstruction tc -> {
                    if (tc.opcode() == Opcode.INSTANCEOF) {
                        popSlotSets(stack, 1);
                        pushSlotSet(stack, Set.of(), 1);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case StackInstruction si -> {
                    applyStackSetOp(si.opcode(), stack);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case FieldInstruction fi -> {
                    int fSize = descriptorSlotSize(fi.field().type().stringValue());
                    String fName = fi.field().name().stringValue();
                    switch (fi.opcode()) {
                        case GETSTATIC -> pushSlotSet(stack, Set.of(), fSize);
                        case PUTSTATIC -> popSlotSets(stack, fSize);
                        case GETFIELD -> {
                            var recv = stack.isEmpty() ? Set.<InitSource>of() : stack.getLast();
                            popSlotSets(stack, 1);
                            var pushed = fi.owner().asInternalName().equals(ownerInternal)
                                    ? unionSets(recv, Set.of(new InitSource.FieldRead(fName)))
                                    : recv;
                            pushSlotSet(stack, pushed, fSize);
                        }
                        case PUTFIELD -> {
                            var val = fSize == 1 && !stack.isEmpty() ? stack.getLast() : Set.<InitSource>of();
                            popSlotSets(stack, fSize + 1);
                            if (fi.owner().asInternalName().equals(ownerInternal)
                                    && readTablesUsedFields.contains(fName)) {
                                sinkSources.addAll(val);
                            }
                        }
                        default -> {}
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case InvokeInstruction inv -> {
                    var desc = inv.typeSymbol();
                    int paramCount = desc.parameterCount();
                    int[] argSizes = new int[paramCount];
                    int totalArgSlots = 0;
                    for (int i = 0; i < paramCount; i++) {
                        argSizes[i] = descriptorSlotSize(desc.parameterType(i).descriptorString());
                        totalArgSlots += argSizes[i];
                    }
                    boolean isStatic = inv.opcode() == Opcode.INVOKESTATIC;
                    int popSlots = totalArgSlots + (isStatic ? 0 : 1);
                    String tOwnerInternal = inv.owner().asInternalName();
                    String tName = inv.name().stringValue();
                    // In a static factory of ownerInternal, passing a TablesUsed value to owner.<init> initializes it.
                    if (inv.opcode() == Opcode.INVOKESPECIAL
                            && tName.equals("<init>")
                            && tOwnerInternal.equals(ownerInternal)) {
                        int argBase = stack.size() - totalArgSlots;
                        int offset = argBase;
                        for (int i = 0; i < paramCount; i++) {
                            if (desc.parameterType(i).descriptorString().equals(TABLES_USED_DESC)
                                    && offset >= 0
                                    && offset < stack.size()) {
                                sinkSources.addAll(stack.get(offset));
                            }
                            offset += argSizes[i];
                        }
                    }
                    var inputs = Set.<InitSource>of();
                    for (int idx = Math.max(0, stack.size() - popSlots); idx < stack.size(); idx++) {
                        inputs = unionSets(inputs, stack.get(idx));
                    }
                    popSlotSets(stack, popSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        var retSources = inputs;
                        var tOwner = byInternalName.get(tOwnerInternal);
                        if (tOwner != null) {
                            if (tOwner.isRecord()
                                    && paramCount == 0
                                    && tOwner.tryGetField(tName).isPresent()) {
                                retSources =
                                        unionSets(retSources, Set.of(new InitSource.RecordComponent(tOwner, tName)));
                            }
                            if (desc.returnType().descriptorString().equals(TABLES_USED_DESC)) {
                                retSources = unionSets(
                                        retSources,
                                        Set.of(new InitSource.TablesCall(tOwner, tName, desc.descriptorString())));
                            }
                        }
                        pushSlotSet(stack, retSources, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case InvokeDynamicInstruction indy -> {
                    var desc = indy.typeSymbol();
                    int totalArgSlots = 0;
                    for (int i = 0; i < desc.parameterCount(); i++) {
                        totalArgSlots +=
                                descriptorSlotSize(desc.parameterType(i).descriptorString());
                    }
                    var inputs = Set.<InitSource>of();
                    for (int idx = Math.max(0, stack.size() - totalArgSlots); idx < stack.size(); idx++) {
                        inputs = unionSets(inputs, stack.get(idx));
                    }
                    for (var arg : indy.bootstrapArgs()) {
                        if (!(arg instanceof DirectMethodHandleDesc dmh)) {
                            continue;
                        }
                        String tOwnerInternal = classDescInternalName(dmh.owner());
                        var tOwner = tOwnerInternal == null ? null : byInternalName.get(tOwnerInternal);
                        if (tOwner == null) {
                            continue;
                        }
                        String tName = dmh.methodName();
                        String tDesc = dmh.lookupDescriptor();
                        if (tOwner.isRecord()
                                && tDesc.startsWith("()")
                                && tOwner.tryGetField(tName).isPresent()) {
                            inputs = unionSets(inputs, Set.of(new InitSource.RecordComponent(tOwner, tName)));
                        }
                        if (tDesc.endsWith(")" + TABLES_USED_DESC)) {
                            inputs = unionSets(inputs, Set.of(new InitSource.TablesCall(tOwner, tName, tDesc)));
                        }
                    }
                    popSlotSets(stack, totalArgSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        pushSlotSet(stack, inputs, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case BranchInstruction bi -> {
                    int popped = switch (bi.opcode()) {
                        case GOTO, GOTO_W -> 0;
                        case IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE, IF_ICMPGT, IF_ICMPLE, IF_ACMPEQ, IF_ACMPNE ->
                            2;
                        default -> 1;
                    };
                    popSlotSets(stack, popped);
                    Integer target = labelToPc.get(bi.target());
                    if (target != null && target < n) {
                        mergeSetState(target, locals, stack, localsIn, stackIn, worklist);
                    }
                    if (bi.opcode() != Opcode.GOTO && bi.opcode() != Opcode.GOTO_W && pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case TableSwitchInstruction tsi -> {
                    popSlotSets(stack, 1);
                    Integer def = labelToPc.get(tsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeSetState(def, locals, stack, localsIn, stackIn, worklist);
                    }
                    for (var c : tsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeSetState(t, locals, stack, localsIn, stackIn, worklist);
                        }
                    }
                }
                case LookupSwitchInstruction lsi -> {
                    popSlotSets(stack, 1);
                    Integer def = labelToPc.get(lsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeSetState(def, locals, stack, localsIn, stackIn, worklist);
                    }
                    for (var c : lsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeSetState(t, locals, stack, localsIn, stackIn, worklist);
                        }
                    }
                }
                case ArrayLoadInstruction ali -> {
                    popSlotSets(stack, 2);
                    pushSlotSet(stack, Set.of(), ali.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ArrayStoreInstruction asi -> {
                    popSlotSets(stack, 2 + asi.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case OperatorInstruction oi -> {
                    applyOperatorSet(oi, stack);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ConvertInstruction ci -> {
                    popSlotSets(stack, ci.fromType().slotSize());
                    pushSlotSet(stack, Set.of(), ci.toType().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case MonitorInstruction _ -> {
                    popSlotSets(stack, 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case IncrementInstruction _, NopInstruction _ -> {
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ReturnInstruction _, ThrowInstruction _ -> {}
                default -> {
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
            }
        }
        return sinkSources;
    }

    private static void recordFieldType(JavaField field, Set<String> targetCoveredTypes) {
        var raw = field.getRawType();
        if (raw.isAssignableTo(TablesUsed.class)) {
            return;
        }
        targetCoveredTypes.add(fieldTypeKey(field));
        if (!(field.getType() instanceof JavaParameterizedType)) {
            targetCoveredTypes.add(raw.getName());
            for (var iface : raw.getAllRawInterfaces()) {
                targetCoveredTypes.add(iface.getName());
            }
        }
    }

    private static void recordCollaboratorType(JavaClass type, Set<String> coveredTypes) {
        coveredTypes.add(type.getName());
        for (var iface : type.getAllRawInterfaces()) {
            coveredTypes.add(iface.getName());
        }
    }

    private static void enqueueConstructorsAndFactories(
            JavaClass owner,
            Map<String, ClassModel> classModels,
            Set<MethodKey> visited,
            Set<MethodKey> initMethods,
            ArrayDeque<MethodKey> queue) {
        var model = parseClassModel(owner, classModels);
        String ownerInternal = internalName(owner);
        String ownerDesc = "L" + ownerInternal + ";";
        for (var m : model.methods()) {
            String mName = m.methodName().stringValue();
            String mDesc = m.methodTypeSymbol().descriptorString();
            if (mName.equals("<init>") || (m.flags().has(AccessFlag.STATIC) && mDesc.endsWith(")" + ownerDesc))) {
                var key = new MethodKey(ownerInternal, mName, mDesc);
                initMethods.add(key);
                visited.remove(key);
                enqueueMethod(key, visited, queue);
            }
        }
    }

    private static void enqueueMethod(MethodKey key, Set<MethodKey> visited, ArrayDeque<MethodKey> queue) {
        if (visited.add(key)) {
            queue.add(key);
        }
    }

    private static void checkRecordTableComponents(
            JavaClass recordType, String path, TablesUsedTrace trace, Set<String> violations) {
        for (var comp : recordType.getFields()) {
            if (comp.getModifiers().contains(JavaModifier.STATIC)
                    || comp.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                continue;
            }
            var raw = comp.getRawType();
            String compKey = recordType.getName() + "." + comp.getName();
            String compPath = path + "." + comp.getName();
            if (raw.isRecord() && holdsTableTrackers(raw)) {
                if (!trace.invokedRecordComponents().contains(compKey)
                        && !trace.collaboratorCoveredTypes().contains(fieldTypeKey(comp))) {
                    violations.add(compPath + " (" + fieldTypeKey(comp) + ") is not reached by tablesUsed(Year)");
                } else {
                    checkRecordTableComponents(raw, compPath, trace, violations);
                }
                continue;
            }
            if (raw.isAssignableTo(TablesUsed.class)) {
                if (!trace.invokedRecordComponents().contains(compKey)) {
                    violations.add(compPath + " (TablesUsed) is not reached by tablesUsed(Year)");
                }
                continue;
            }
            boolean isTracker = raw.isAssignableTo(ByYear.class)
                    || raw.isAssignableTo(IndexedByYear.class)
                    || raw.isAssignableTo(IndexedByQuarter.class)
                    || raw.isAssignableTo(Undated.class)
                    || (raw.isAssignableTo(ByProvince.class) && byProvinceCarriesTables(comp));
            if (isTracker
                    && !trace.invokedRecordComponents().contains(compKey)
                    && !trace.collaboratorCoveredTypes().contains(fieldTypeKey(comp))) {
                violations.add(compPath + " (" + fieldTypeKey(comp) + ") is not reached by tablesUsed(Year)");
            }
        }
    }

    private static boolean allRecordTableComponentsCovered(
            JavaClass recordType, Set<String> allCoveredTypes, Set<String> invokedRecordComponents) {
        for (var comp : recordType.getFields()) {
            if (comp.getModifiers().contains(JavaModifier.STATIC)
                    || comp.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                continue;
            }
            var raw = comp.getRawType();
            String compKey = recordType.getName() + "." + comp.getName();
            if (raw.isRecord() && holdsTableTrackers(raw)) {
                if (!invokedRecordComponents.contains(compKey) && !allCoveredTypes.contains(fieldTypeKey(comp))) {
                    return false;
                }
                if (!allRecordTableComponentsCovered(raw, allCoveredTypes, invokedRecordComponents)) {
                    return false;
                }
                continue;
            }
            if (raw.isAssignableTo(TablesUsed.class)) {
                if (!invokedRecordComponents.contains(compKey)) {
                    return false;
                }
                continue;
            }
            boolean isTracker = raw.isAssignableTo(ByYear.class)
                    || raw.isAssignableTo(IndexedByYear.class)
                    || raw.isAssignableTo(IndexedByQuarter.class)
                    || raw.isAssignableTo(Undated.class)
                    || (raw.isAssignableTo(ByProvince.class) && byProvinceCarriesTables(comp));
            if (isTracker
                    && !invokedRecordComponents.contains(compKey)
                    && !allCoveredTypes.contains(fieldTypeKey(comp))) {
                return false;
            }
        }
        return true;
    }

    private static @Nullable MethodModel findMethodModel(
            JavaClass owner, String name, String descriptor, Map<String, ClassModel> classModels) {
        var model = parseClassModel(owner, classModels);
        for (var m : model.methods()) {
            if (m.methodName().equalsString(name)
                    && m.methodTypeSymbol().descriptorString().equals(descriptor)) {
                return m;
            }
        }
        return null;
    }

    private static ClassModel parseClassModel(JavaClass javaClass, Map<String, ClassModel> cache) {
        return cache.computeIfAbsent(javaClass.getName(), _ -> ClassFile.of().parse(bytes(javaClass)));
    }

    private static boolean declaresTablesUsedYear(JavaClass c) {
        return c.getMethods().stream()
                .anyMatch(m -> m.getName().equals("tablesUsed")
                        && m.getRawParameterTypes().size() == 1
                        && m.getRawParameterTypes().getFirst().isEquivalentTo(Year.class)
                        && m.getRawReturnType().isAssignableTo(TablesUsed.class));
    }

    private static boolean byProvinceCarriesTables(JavaField field) {
        if (!(field.getType() instanceof JavaParameterizedType pt)
                || pt.getActualTypeArguments().isEmpty()) {
            return true;
        }
        var strategy = pt.getActualTypeArguments().getFirst().toErasure();
        return strategy.getAllMethods().stream()
                .anyMatch(m -> m.getRawReturnType().isAssignableTo(TablesUsed.class));
    }

    private static boolean holdsTableTrackers(JavaClass type) {
        return type.getFields().stream()
                .filter(f -> !f.getModifiers().contains(JavaModifier.STATIC)
                        && !f.getModifiers().contains(JavaModifier.SYNTHETIC))
                .anyMatch(f -> {
                    var raw = f.getRawType();
                    return raw.isAssignableTo(ByYear.class)
                            || raw.isAssignableTo(IndexedByYear.class)
                            || raw.isAssignableTo(IndexedByQuarter.class)
                            || raw.isAssignableTo(Undated.class)
                            || raw.isAssignableTo(TablesUsed.class)
                            || (raw.isAssignableTo(ByProvince.class) && byProvinceCarriesTables(f))
                            || (raw.isRecord() && holdsTableTrackers(raw));
                });
    }

    private static boolean hasTablesUsedAccessor(JavaClass type) {
        return type.getAllMethods().stream()
                .anyMatch(m -> m.getName().equals("tablesUsed")
                        && m.getRawReturnType().isAssignableTo(TablesUsed.class)
                        && (m.getRawParameterTypes().isEmpty()
                                || (m.getRawParameterTypes().size() == 1
                                        && m.getRawParameterTypes().getFirst().isEquivalentTo(Year.class))));
    }

    /**
     * True when every table-bearing field of a collaborator's concrete implementation(s) is already covered directly by
     * the enclosing calculator's {@code tablesUsed(Year)} (e.g. {@code DefaultRrspCalculator} reading {@code rules} and
     * {@code provinces} directly rather than via {@code LumpSumWithholding}).
     */
    private static boolean collaboratorTablesAlreadyCovered(
            JavaClass collaborator,
            Map<String, List<JavaClass>> concreteImpls,
            Set<String> coveredTypes,
            Set<String> invokedRecordComponents) {
        var impls = concreteImpls.getOrDefault(internalName(collaborator), List.of());
        if (impls.isEmpty()) {
            return false;
        }
        for (var impl : impls) {
            boolean foundAny = false;
            for (var field : impl.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                var raw = field.getRawType();
                if (raw.isAssignableTo(TablesUsed.class)) {
                    return false;
                }
                if (raw.isRecord() && holdsTableTrackers(raw)) {
                    foundAny = true;
                    if (!coveredTypes.contains(fieldTypeKey(field))
                            || !allRecordTableComponentsCovered(raw, coveredTypes, invokedRecordComponents)) {
                        return false;
                    }
                    continue;
                }
                boolean tableBearing = raw.isAssignableTo(ByYear.class)
                        || raw.isAssignableTo(IndexedByYear.class)
                        || raw.isAssignableTo(IndexedByQuarter.class)
                        || raw.isAssignableTo(Undated.class)
                        || (raw.isAssignableTo(ByProvince.class) && byProvinceCarriesTables(field))
                        || (!PAYMENT_DATE_TABLES.contains(raw.getName()) && hasTablesUsedAccessor(raw));
                if (!tableBearing) {
                    continue;
                }
                foundAny = true;
                String key = fieldTypeKey(field);
                boolean covered = coveredTypes.contains(key)
                        || (!(field.getType() instanceof JavaParameterizedType)
                                && coveredTypes.contains(raw.getName()));
                if (!covered) {
                    return false;
                }
            }
            if (!foundAny) {
                return false;
            }
        }
        return true;
    }

    private static String fieldTypeKey(JavaField field) {
        return typeSignature(field.getType());
    }

    private static String typeSignature(JavaType type) {
        if (type instanceof JavaParameterizedType pt) {
            var args = pt.getActualTypeArguments().stream()
                    .map(ConventionRulesTest::typeSignature)
                    .collect(java.util.stream.Collectors.joining(", "));
            return pt.toErasure().getName() + "<" + args + ">";
        }
        return type.toErasure().getName();
    }

    private static String internalName(JavaClass javaClass) {
        return javaClass.getName().replace('.', '/');
    }

    private static @Nullable String classDescInternalName(ClassDesc desc) {
        String s = desc.descriptorString();
        if (s.startsWith("L") && s.endsWith(";")) {
            return s.substring(1, s.length() - 1);
        }
        return null;
    }

    /**
     * UI summary requests that intentionally accept partial unvalidated rows while the user edits a page
     * ({@code DefaultBudgetSummarizer}, {@code DefaultPlanInputSummarizer}, {@code DefaultPortfolioSummarizer}).
     */
    private static final Set<String> UNVALIDATED_UI_SUMMARY_REQUESTS = Set.of(
            PLANNING + ".budget.BudgetSummarizer$BudgetSummaryRequest",
            PLANNING + ".projection.PlanInputSummarizer$PlanInputSummaryRequest",
            PLANNING + ".investment.PortfolioSummarizer$PortfolioSummaryRequest",
            PLANNING + ".investment.PortfolioSummarizer$PortfolioSummaryRequest$AccountInvestments");

    private static final Set<String> LEAF_REQUEST_VALUE_TYPES = Set.of(
            Money.class.getName(),
            Rate.class.getName(),
            Factor.class.getName(),
            Ratio.class.getName(),
            UnitPrice.class.getName(),
            Units.class.getName(),
            Fraction.class.getName(),
            WorkingMoney.class.getName(),
            TaxYear.class.getName(),
            BenefitYear.class.getName());

    /**
     * Every validated request DTO carrying a nested request DTO (directly or inside a {@link Collection} or
     * {@link Map}) must annotate the field or container element/value type with {@link Valid} so Bean Validation
     * cascades into it. Outer requests wrapping {@link ProjectionRequest} omit {@code @Valid} on {@code plan} because
     * {@code PlanNormalizer} normalizes and validates the plan separately.
     */
    @Test
    void requestDtosValidateNestedObjects() {
        JavaClasses classes = ImportedClasses.main();
        var requestModels = RuleScopes.requestModels(classes);
        var jsonRequestModels = jsonRequestModels(classes, requestModels);
        var byName = new HashMap<String, JavaClass>();
        for (var javaClass : classes) {
            byName.put(javaClass.getName(), javaClass);
        }
        var violations = new TreeSet<String>();
        int checkedDtos = 0;
        for (var javaClass : jsonRequestModels) {
            if (javaClass.isInterface()
                    || javaClass.isEnum()
                    || javaClass.getSimpleName().endsWith("Builder")
                    || UNVALIDATED_UI_SUMMARY_REQUESTS.contains(javaClass.getName())) {
                continue;
            }
            boolean isJsonRequestDto = javaClass.isAnnotatedWith(JsonDeserialize.class)
                    || javaClass.isAnnotatedWith(JsonTypeInfo.class)
                    || javaClass.isAnnotatedWith(JsonSubTypes.class)
                    || (javaClass.isRecord()
                            && isValidatedNestedRequestDto(
                                    javaClass, requestModels, jsonRequestModels, new HashSet<>()));
            if (!isJsonRequestDto) {
                continue;
            }
            checkedDtos++;
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)
                        || field.isAnnotatedWith(JsonIgnore.class)
                        || field.getRawType().isEquivalentTo(ProjectionRequest.class)) {
                    continue;
                }
                var reflected = field.reflect();
                boolean fieldHasValid = reflected.isAnnotationPresent(Valid.class)
                        || reflected.getAnnotatedType().isAnnotationPresent(Valid.class);
                checkNestedValid(
                        javaClass.getName() + "." + field.getName(),
                        reflected.getAnnotatedType(),
                        fieldHasValid,
                        byName,
                        requestModels,
                        jsonRequestModels,
                        violations);
            }
        }
        assertThat(checkedDtos).as("request DTO classes checked for @Valid").isGreaterThan(50);
        assertThat(violations)
                .as("request DTO fields missing @Valid on nested request DTO or container element/value")
                .isEmpty();
    }

    /**
     * Request DTOs actually read from JSON ({@code @PostMapping} parameters, {@code @JsonDeserialize}/{@code @JsonTypeInfo}/
     * {@code @JsonSubTypes} request models, and validated request records) plus every request model transitively
     * reachable through their non-static, non-ignored fields, supertypes, and polymorphic subtypes. Excludes internal
     * method-return helper records that happen to live inside or end with {@code Request}.
     */
    private static Set<JavaClass> jsonRequestModels(JavaClasses classes, Set<JavaClass> requestModels) {
        var queue = new ArrayDeque<JavaClass>();
        var seen = new HashSet<JavaClass>();
        for (var c : requestModels) {
            if (c.isEnum() || c.getSimpleName().endsWith("Builder")) {
                continue;
            }
            if ((c.isAnnotatedWith(JsonDeserialize.class)
                            || c.isAnnotatedWith(JsonTypeInfo.class)
                            || c.isAnnotatedWith(JsonSubTypes.class)
                            || (c.isRecord() && hasJakartaValidationConstraint(c)))
                    && seen.add(c)) {
                queue.add(c);
            }
        }
        for (var c : classes) {
            if (!c.isAnnotatedWith(RestController.class)) {
                continue;
            }
            for (var method : c.getMethods()) {
                if (!method.isAnnotatedWith(PostMapping.class)) {
                    continue;
                }
                for (var param : method.getParameterTypes()) {
                    for (var raw : param.getAllInvolvedRawTypes()) {
                        var elem = raw.getBaseComponentType();
                        if (requestModels.contains(elem)
                                && !elem.isEnum()
                                && !elem.getSimpleName().endsWith("Builder")
                                && seen.add(elem)) {
                            queue.add(elem);
                        }
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            var cur = queue.removeFirst();
            for (var field : cur.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC) || field.isAnnotatedWith(JsonIgnore.class)) {
                    continue;
                }
                for (var raw : field.getType().getAllInvolvedRawTypes()) {
                    var elem = raw.getBaseComponentType();
                    if (requestModels.contains(elem)
                            && !elem.isEnum()
                            && !elem.getSimpleName().endsWith("Builder")
                            && seen.add(elem)) {
                        queue.add(elem);
                    }
                }
            }
            cur.getRawSuperclass()
                    .filter(s -> requestModels.contains(s) && !s.isEnum() && seen.add(s))
                    .ifPresent(queue::add);
            if (cur.isAnnotatedWith(JsonTypeInfo.class) || cur.isAnnotatedWith(JsonSubTypes.class)) {
                for (var sub : cur.getSubclasses()) {
                    if (requestModels.contains(sub)
                            && !sub.isEnum()
                            && !sub.getSimpleName().endsWith("Builder")
                            && seen.add(sub)) {
                        queue.add(sub);
                    }
                }
            }
        }
        return Set.copyOf(seen);
    }

    private static void checkNestedValid(
            String fieldLabel,
            AnnotatedType annotatedType,
            boolean parentHasValid,
            Map<String, JavaClass> byName,
            Set<JavaClass> requestModels,
            Set<JavaClass> jsonRequestModels,
            Set<String> violations) {
        Type type = annotatedType.getType();
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> rawClass) {
            if (Collection.class.isAssignableFrom(rawClass)
                    && annotatedType instanceof AnnotatedParameterizedType apt
                    && apt.getAnnotatedActualTypeArguments().length >= 1) {
                var elem = apt.getAnnotatedActualTypeArguments()[0];
                checkNestedValid(
                        fieldLabel,
                        elem,
                        isContainerType(elem.getType()) ? false : parentHasValid,
                        byName,
                        requestModels,
                        jsonRequestModels,
                        violations);
                return;
            }
            if (Map.class.isAssignableFrom(rawClass)
                    && annotatedType instanceof AnnotatedParameterizedType apt
                    && apt.getAnnotatedActualTypeArguments().length >= 2) {
                var key = apt.getAnnotatedActualTypeArguments()[0];
                var value = apt.getAnnotatedActualTypeArguments()[1];
                checkNestedValid(fieldLabel, key, false, byName, requestModels, jsonRequestModels, violations);
                checkNestedValid(
                        fieldLabel,
                        value,
                        isContainerType(value.getType()) ? false : parentHasValid,
                        byName,
                        requestModels,
                        jsonRequestModels,
                        violations);
                return;
            }
        }
        boolean hasValid = parentHasValid || annotatedType.isAnnotationPresent(Valid.class);
        Class<?> targetClass = rawClassOf(type);
        if (targetClass == null) {
            return;
        }
        var target = byName.get(targetClass.getName());
        if (target != null
                && isValidatedNestedRequestDto(target, requestModels, jsonRequestModels, new HashSet<>())
                && !hasValid) {
            violations.add(fieldLabel + " (" + target.getSimpleName() + ") is missing @Valid");
        }
    }

    private static boolean isContainerType(Type type) {
        Class<?> raw = rawClassOf(type);
        return raw != null && (Collection.class.isAssignableFrom(raw) || Map.class.isAssignableFrom(raw));
    }

    private static @Nullable Class<?> rawClassOf(Type type) {
        if (type instanceof Class<?> cls) {
            return cls.isArray() ? cls.getComponentType() : cls;
        }
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> cls) {
            return cls;
        }
        if (type instanceof WildcardType wt && wt.getUpperBounds().length > 0) {
            return rawClassOf(wt.getUpperBounds()[0]);
        }
        return null;
    }

    private static boolean isValidatedNestedRequestDto(
            JavaClass type, Set<JavaClass> requestModels, Set<JavaClass> jsonRequestModels, Set<JavaClass> visiting) {
        if (!requestModels.contains(type)
                || type.isEnum()
                || type.isPrimitive()
                || type.isAssignableTo(Id.class)
                || type.isEquivalentTo(ProjectionRequest.class)
                || LEAF_REQUEST_VALUE_TYPES.contains(type.getName())
                || UNVALIDATED_UI_SUMMARY_REQUESTS.contains(type.getName())
                || type.getPackageName().startsWith("java.")) {
            return false;
        }
        if (!type.isRecord()) {
            return true;
        }
        if (hasJakartaValidationConstraint(type)) {
            return true;
        }
        if (!jsonRequestModels.contains(type) || !visiting.add(type)) {
            return false;
        }
        try {
            for (var field : type.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)
                        || field.isAnnotatedWith(JsonIgnore.class)) {
                    continue;
                }
                for (var raw : field.getType().getAllInvolvedRawTypes()) {
                    var elem = raw.getBaseComponentType();
                    if (isValidatedNestedRequestDto(elem, requestModels, jsonRequestModels, visiting)) {
                        return true;
                    }
                }
            }
            return false;
        } finally {
            visiting.remove(type);
        }
    }

    private static boolean hasJakartaValidationConstraint(JavaClass javaClass) {
        try {
            Class<?> reflected = javaClass.reflect();
            if (hasConstraintAnnotation(reflected.getAnnotations())) {
                return true;
            }
            for (var field : reflected.getDeclaredFields()) {
                if (hasConstraintAnnotation(field.getAnnotations())
                        || hasConstraintAnnotation(field.getAnnotatedType().getAnnotations())) {
                    return true;
                }
            }
            if (reflected.isRecord()) {
                for (var component : reflected.getRecordComponents()) {
                    if (hasConstraintAnnotation(component.getAnnotations())
                            || hasConstraintAnnotation(
                                    component.getAnnotatedType().getAnnotations())) {
                        return true;
                    }
                }
            }
            return false;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean hasConstraintAnnotation(java.lang.annotation.Annotation[] annotations) {
        for (var ann : annotations) {
            if (ann.annotationType().equals(Valid.class)
                    || ann.annotationType().isAnnotationPresent(Constraint.class)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Never concatenate dynamic values or user input into a Bean Validation message template passed to
     * {@link Violations#at(String, Object...)} (docs/code.md, Model): pass dynamic values through
     * {@link Violations#parameter(String, Object)} so Hibernate Validator never EL-interpolates them.
     */
    @Test
    void validatorsPassConstantTemplatesToViolations() {
        JavaClasses classes = ImportedClasses.main();
        var byInternalName = indexByInternalName(classes);
        var concreteImpls = indexConcreteImpls(classes);
        var constraintAnnotationInternals = new HashSet<String>();
        for (var javaClass : classes) {
            if (javaClass.isAnnotation() && javaClass.isAnnotatedWith(Constraint.class)) {
                constraintAnnotationInternals.add(internalName(javaClass));
            }
        }
        var classModels = new HashMap<String, ClassModel>();
        var constantRulesCache = new HashMap<MethodKey, Boolean>();
        var families = new HashMap<String, List<JavaClass>>();
        for (var javaClass : classes) {
            if (javaClass.isEquivalentTo(Violations.class)) {
                continue;
            }
            var outermost = javaClass;
            while (outermost.getEnclosingClass().isPresent()) {
                outermost = outermost.getEnclosingClass().get();
            }
            families.computeIfAbsent(outermost.getName(), _ -> new ArrayList<>())
                    .add(javaClass);
        }
        var violations = new TreeSet<String>();
        int checkedFamilies = 0;
        for (var family : families.values()) {
            boolean callsViolationsAt = family.stream()
                    .flatMap(c -> c.getMethodCallsFromSelf().stream())
                    .anyMatch(call -> call.getTargetOwner().isEquivalentTo(Violations.class)
                            && call.getName().equals("at")
                            && call.getTarget().getRawParameterTypes().size() == 2
                            && call.getTarget()
                                    .getRawParameterTypes()
                                    .getFirst()
                                    .isEquivalentTo(String.class));
            if (!callsViolationsAt) {
                continue;
            }
            checkedFamilies++;
            checkFamilyViolationTemplates(
                    family,
                    constraintAnnotationInternals,
                    byInternalName,
                    concreteImpls,
                    classModels,
                    constantRulesCache,
                    violations);
        }
        assertThat(checkedFamilies)
                .as("validator families calling Violations.at checked")
                .isGreaterThan(50);
        assertThat(violations)
                .as("Violations.at(String, Object...) calls passing non-constant message templates")
                .isEmpty();
    }

    private static void checkFamilyViolationTemplates(
            List<JavaClass> family,
            Set<String> constraintAnnotationInternals,
            Map<String, JavaClass> byInternalName,
            Map<String, List<JavaClass>> concreteImpls,
            Map<String, ClassModel> classModels,
            Map<MethodKey, Boolean> constantRulesCache,
            Set<String> violations) {
        var familyOwners = new HashSet<String>();
        var methodsByKey = new HashMap<MethodKey, MethodModel>();
        for (var cls : family) {
            var model = parseClassModel(cls, classModels);
            String owner = model.thisClass().asInternalName();
            familyOwners.add(owner);
            for (var method : model.methods()) {
                if (method.code().isPresent()) {
                    var key = new MethodKey(
                            owner,
                            method.methodName().stringValue(),
                            method.methodTypeSymbol().descriptorString());
                    methodsByKey.put(key, method);
                }
            }
        }
        var initialParamTaint = new HashMap<MethodKey, BitSet>();
        var taintedReturns = new HashSet<MethodKey>();
        var taintedFields = new HashSet<String>();
        var checkingRules = new HashSet<MethodKey>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var entry : methodsByKey.entrySet()) {
                var key = entry.getKey();
                var method = entry.getValue();
                var initLocals = initialParamTaint.getOrDefault(key, new BitSet());
                var step = analyzeViolationTemplateTaint(
                        key,
                        method,
                        initLocals,
                        familyOwners,
                        methodsByKey,
                        taintedReturns,
                        taintedFields,
                        initialParamTaint,
                        constraintAnnotationInternals,
                        byInternalName,
                        concreteImpls,
                        classModels,
                        constantRulesCache,
                        checkingRules);
                if (step.returnsTainted() && taintedReturns.add(key)) {
                    changed = true;
                }
                if (step.propagated()) {
                    changed = true;
                }
                violations.addAll(step.violations());
            }
        }
    }

    private record TaintStepResult(boolean returnsTainted, boolean propagated, Set<String> violations) {}

    private static TaintStepResult analyzeViolationTemplateTaint(
            MethodKey currentKey,
            MethodModel method,
            BitSet initialTaintedLocals,
            Set<String> familyOwners,
            Map<MethodKey, MethodModel> methodsByKey,
            Set<MethodKey> taintedReturns,
            Set<String> taintedFields,
            Map<MethodKey, BitSet> initialParamTaint,
            Set<String> constraintAnnotationInternals,
            Map<String, JavaClass> byInternalName,
            Map<String, List<JavaClass>> concreteImpls,
            Map<String, ClassModel> classModels,
            Map<MethodKey, Boolean> constantRulesCache,
            Set<MethodKey> checkingRules) {
        var code = method.code().orElseThrow();
        var instrs = new ArrayList<Instruction>();
        var labelToPc = new HashMap<Label, Integer>();
        var catches = new ArrayList<ExceptionCatch>();
        for (var element : code.elementList()) {
            if (element instanceof LabelTarget lt) {
                labelToPc.put(lt.label(), instrs.size());
            } else if (element instanceof Instruction ins) {
                instrs.add(ins);
            } else if (element instanceof ExceptionCatch ec) {
                catches.add(ec);
            }
        }
        int n = instrs.size();
        if (n == 0) {
            return new TaintStepResult(false, false, Set.of());
        }
        int maxStack = code instanceof CodeAttribute ca ? Math.max(ca.maxStack() + 2, 16) : 64;
        var localsIn = new BitSet[n];
        var stackIn = new BitSet[n];
        var depthIn = new int[n];
        Arrays.fill(depthIn, -1);

        var worklist = new ArrayDeque<Integer>();
        localsIn[0] = (BitSet) initialTaintedLocals.clone();
        stackIn[0] = new BitSet();
        depthIn[0] = 0;
        worklist.add(0);

        boolean returnsTainted = false;
        boolean propagated = false;
        var found = new LinkedHashSet<String>();
        while (!worklist.isEmpty()) {
            int pc = worklist.removeFirst();
            var locals = (BitSet) localsIn[pc].clone();
            var stack = (BitSet) stackIn[pc].clone();
            int sp = depthIn[pc];
            var ins = instrs.get(pc);

            for (var ec : catches) {
                Integer start = labelToPc.get(ec.tryStart());
                Integer end = labelToPc.get(ec.tryEnd());
                Integer handler = labelToPc.get(ec.handler());
                if (start != null && end != null && handler != null && pc >= start && pc < end && handler < n) {
                    mergeState(handler, locals, new BitSet(), 1, localsIn, stackIn, depthIn, worklist);
                }
            }

            switch (ins) {
                case LoadInstruction li -> {
                    boolean t = li.typeKind() == TypeKind.REFERENCE && locals.get(li.slot());
                    sp = push(stack, sp, t, li.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case StoreInstruction si -> {
                    int size = si.typeKind().slotSize();
                    boolean t = si.typeKind() == TypeKind.REFERENCE && sp > 0 && stack.get(sp - 1);
                    sp = pop(stack, sp, size);
                    locals.set(si.slot(), t);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ConstantInstruction ci -> {
                    sp = push(stack, sp, false, ci.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case NewObjectInstruction _, NewPrimitiveArrayInstruction _, NewReferenceArrayInstruction _ -> {
                    if (ins instanceof NewPrimitiveArrayInstruction || ins instanceof NewReferenceArrayInstruction) {
                        sp = pop(stack, sp, 1);
                    }
                    sp = push(stack, sp, false, 1);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case NewMultiArrayInstruction nma -> {
                    sp = pop(stack, sp, nma.dimensions());
                    sp = push(stack, sp, false, 1);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case TypeCheckInstruction tc -> {
                    if (tc.opcode() == Opcode.INSTANCEOF) {
                        sp = pop(stack, sp, 1);
                        sp = push(stack, sp, false, 1);
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case StackInstruction si -> {
                    sp = applyStackOp(si.opcode(), stack, sp, maxStack);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case FieldInstruction fi -> {
                    String fDesc = fi.field().type().stringValue();
                    int fSize = descriptorSlotSize(fDesc);
                    String fOwner = fi.owner().asInternalName();
                    String fKey = fOwner + "." + fi.field().name().stringValue();
                    switch (fi.opcode()) {
                        case GETSTATIC -> sp = push(stack, sp, taintedFields.contains(fKey), fSize);
                        case PUTSTATIC -> {
                            boolean valTainted = fSize == 1 && sp > 0 && stack.get(sp - 1);
                            sp = pop(stack, sp, fSize);
                            if (valTainted && familyOwners.contains(fOwner)) {
                                if (taintedFields.add(fKey)) {
                                    propagated = true;
                                }
                            }
                        }
                        case GETFIELD -> {
                            sp = pop(stack, sp, 1);
                            boolean externalStringOrObject = !familyOwners.contains(fOwner) && isStringOrObject(fDesc);
                            sp = push(stack, sp, taintedFields.contains(fKey) || externalStringOrObject, fSize);
                        }
                        case PUTFIELD -> {
                            boolean valTainted = fSize == 1 && sp > 0 && stack.get(sp - 1);
                            sp = pop(stack, sp, fSize + 1);
                            if (valTainted && familyOwners.contains(fOwner)) {
                                if (taintedFields.add(fKey)) {
                                    propagated = true;
                                }
                            }
                        }
                        default -> {}
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case InvokeInstruction inv -> {
                    var desc = inv.typeSymbol();
                    int paramCount = desc.parameterCount();
                    int[] argSizes = new int[paramCount];
                    int totalArgSlots = 0;
                    for (int i = 0; i < paramCount; i++) {
                        argSizes[i] = descriptorSlotSize(desc.parameterType(i).descriptorString());
                        totalArgSlots += argSizes[i];
                    }
                    boolean isStatic = inv.opcode() == Opcode.INVOKESTATIC;
                    int firstArgBase = sp - totalArgSlots;
                    int receiverSlot = firstArgBase - 1;
                    boolean receiverTainted = !isStatic && receiverSlot >= 0 && stack.get(receiverSlot);
                    boolean[] argTainted = new boolean[paramCount];
                    int offset = firstArgBase;
                    for (int i = 0; i < paramCount; i++) {
                        argTainted[i] = offset >= 0 && stack.get(offset);
                        offset += argSizes[i];
                    }
                    String owner = inv.owner().asInternalName();
                    String mName = inv.name().stringValue();
                    String mDesc = desc.descriptorString();

                    // Sink: Violations.at(String, Object...)
                    if (owner.equals(VIOLATIONS_INTERNAL)
                            && mName.equals("at")
                            && mDesc.equals(VIOLATIONS_AT_DESC)
                            && paramCount == 2
                            && argTainted[0]) {
                        found.add(currentKey.ownerInternal().replace('/', '.') + "." + currentKey.name()
                                + " passes a dynamic message template to Violations.at(String, Object...)");
                    }

                    // Propagate tainted args into callee methods within the same validator family.
                    if (familyOwners.contains(owner)) {
                        var targetKey = new MethodKey(owner, mName, mDesc);
                        var targetMethod = methodsByKey.get(targetKey);
                        if (targetMethod != null) {
                            propagated |= propagateArgsToMethod(targetKey, targetMethod, argTainted, initialParamTaint);
                        }
                    }

                    sp = pop(stack, sp, totalArgSlots + (isStatic ? 0 : 1));
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        boolean retTainted = isDynamicStringResult(
                                owner,
                                mName,
                                mDesc,
                                desc.returnType().descriptorString(),
                                receiverTainted,
                                argTainted,
                                familyOwners,
                                methodsByKey,
                                taintedReturns,
                                constraintAnnotationInternals,
                                byInternalName,
                                concreteImpls,
                                classModels,
                                constantRulesCache,
                                checkingRules);
                        sp = push(stack, sp, retTainted, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case InvokeDynamicInstruction indy -> {
                    var desc = indy.typeSymbol();
                    int paramCount = desc.parameterCount();
                    int[] argSizes = new int[paramCount];
                    int totalArgSlots = 0;
                    for (int i = 0; i < paramCount; i++) {
                        argSizes[i] = descriptorSlotSize(desc.parameterType(i).descriptorString());
                        totalArgSlots += argSizes[i];
                    }
                    int firstArgBase = sp - totalArgSlots;
                    boolean[] argTainted = new boolean[paramCount];
                    int offset = firstArgBase;
                    for (int i = 0; i < paramCount; i++) {
                        argTainted[i] = offset >= 0 && stack.get(offset);
                        offset += argSizes[i];
                    }
                    boolean isConcat = indy.bootstrapMethod().owner().equals(STRING_CONCAT_FACTORY);
                    boolean retTainted = isConcat;
                    if (indy.bootstrapMethod().owner().equals(LAMBDA_METAFACTORY)) {
                        for (var bArg : indy.bootstrapArgs()) {
                            if (bArg instanceof DirectMethodHandleDesc dmh) {
                                String targetOwner = classDescInternalName(dmh.owner());
                                if (targetOwner == null) {
                                    continue;
                                }
                                String lookupDesc = dmh.lookupDescriptor();
                                int closeParen = lookupDesc.lastIndexOf(')');
                                String retDesc = closeParen >= 0 ? lookupDesc.substring(closeParen + 1) : "";
                                if (familyOwners.contains(targetOwner)) {
                                    var targetKey = new MethodKey(targetOwner, dmh.methodName(), lookupDesc);
                                    var targetMethod = methodsByKey.get(targetKey);
                                    if (targetMethod != null) {
                                        propagated |= propagateCapturedArgsToLambda(
                                                targetKey, targetMethod, argTainted, initialParamTaint);
                                        if (taintedReturns.contains(targetKey)) {
                                            retTainted = true;
                                        }
                                    } else if (!constraintAnnotationInternals.contains(targetOwner)
                                            && isStringOrObject(retDesc)) {
                                        retTainted = true;
                                    }
                                } else if (isDynamicStringResult(
                                        targetOwner,
                                        dmh.methodName(),
                                        lookupDesc,
                                        retDesc,
                                        false,
                                        new boolean[0],
                                        familyOwners,
                                        methodsByKey,
                                        taintedReturns,
                                        constraintAnnotationInternals,
                                        byInternalName,
                                        concreteImpls,
                                        classModels,
                                        constantRulesCache,
                                        checkingRules)) {
                                    retTainted = true;
                                }
                            }
                        }
                    }
                    sp = pop(stack, sp, totalArgSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        sp = push(stack, sp, retTainted, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case BranchInstruction bi -> {
                    int popped = switch (bi.opcode()) {
                        case GOTO, GOTO_W -> 0;
                        case IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE, IF_ICMPGT, IF_ICMPLE, IF_ACMPEQ, IF_ACMPNE ->
                            2;
                        default -> 1;
                    };
                    sp = pop(stack, sp, popped);
                    Integer target = labelToPc.get(bi.target());
                    if (target != null && target < n) {
                        mergeState(target, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                    if (bi.opcode() != Opcode.GOTO && bi.opcode() != Opcode.GOTO_W && pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case LookupSwitchInstruction lsi -> {
                    sp = pop(stack, sp, 1);
                    Integer def = labelToPc.get(lsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeState(def, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                    for (var c : lsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeState(t, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                        }
                    }
                }
                case TableSwitchInstruction tsi -> {
                    sp = pop(stack, sp, 1);
                    Integer def = labelToPc.get(tsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeState(def, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                    for (var c : tsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeState(t, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                        }
                    }
                }
                case ArrayLoadInstruction ali -> {
                    sp = pop(stack, sp, 2);
                    sp = push(
                            stack,
                            sp,
                            ali.opcode() == Opcode.AALOAD,
                            ali.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ArrayStoreInstruction asi -> {
                    sp = pop(stack, sp, 2 + asi.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case OperatorInstruction oi -> {
                    sp = applyOperator(oi, stack, sp);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ConvertInstruction ci -> {
                    sp = pop(stack, sp, ci.fromType().slotSize());
                    sp = push(stack, sp, false, ci.toType().slotSize());
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case MonitorInstruction _ -> {
                    sp = pop(stack, sp, 1);
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case IncrementInstruction _, NopInstruction _ -> {
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
                case ReturnInstruction ri -> {
                    if (ri.opcode() == Opcode.ARETURN && sp > 0 && stack.get(sp - 1)) {
                        returnsTainted = true;
                    }
                }
                case ThrowInstruction _ -> {}
                default -> {
                    if (pc + 1 < n) {
                        mergeState(pc + 1, locals, stack, sp, localsIn, stackIn, depthIn, worklist);
                    }
                }
            }
        }
        return new TaintStepResult(returnsTainted, propagated, found);
    }

    private static boolean propagateArgsToMethod(
            MethodKey targetKey,
            MethodModel targetMethod,
            boolean[] argTainted,
            Map<MethodKey, BitSet> initialParamTaint) {
        var type = targetMethod.methodTypeSymbol();
        int slot = targetMethod.flags().has(AccessFlag.STATIC) ? 0 : 1;
        var bits = initialParamTaint.computeIfAbsent(targetKey, _ -> new BitSet());
        boolean changed = false;
        int limit = Math.min(argTainted.length, type.parameterCount());
        for (int i = 0; i < limit; i++) {
            if (argTainted[i] && !bits.get(slot)) {
                bits.set(slot);
                changed = true;
            }
            slot += descriptorSlotSize(type.parameterType(i).descriptorString());
        }
        return changed;
    }

    private static boolean propagateCapturedArgsToLambda(
            MethodKey targetKey,
            MethodModel targetMethod,
            boolean[] capturedTainted,
            Map<MethodKey, BitSet> initialParamTaint) {
        boolean isStatic = targetMethod.flags().has(AccessFlag.STATIC);
        var type = targetMethod.methodTypeSymbol();
        var bits = initialParamTaint.computeIfAbsent(targetKey, _ -> new BitSet());
        boolean changed = false;
        // For an instance lambda, captured arg 0 is `this` (slot 0); remaining captured args are leading params.
        int startIdx = isStatic ? 0 : 1;
        int slot = isStatic ? 0 : 1;
        int paramIdx = 0;
        for (int i = startIdx; i < capturedTainted.length && paramIdx < type.parameterCount(); i++, paramIdx++) {
            if (capturedTainted[i] && !bits.get(slot)) {
                bits.set(slot);
                changed = true;
            }
            slot += descriptorSlotSize(type.parameterType(paramIdx).descriptorString());
        }
        return changed;
    }

    /**
     * Allowlist for external methods returning {@code String} or {@code Object}: unknown external methods are treated as
     * tainted by default (covering {@code String.trim/strip/replace/substring/valueOf}, {@code Object.toString},
     * {@code ValidationError.message}, {@code List.get}, {@code Map.get}, etc.). Only {@code Optional}/{@code Objects}
     * taint-preserving wrappers, {@code ConstraintValidatorContext.getDefaultConstraintMessageTemplate()},
     * {@code Violations.defaultMessage()}, {@code @Constraint} annotation attributes, same-family methods tracked via
     * {@code taintedReturns}, and application {@code *Rules} methods proven constant across all concrete
     * implementations are allowlisted.
     */
    private static boolean isDynamicStringResult(
            String owner,
            String name,
            String descriptor,
            String returnTypeDesc,
            boolean receiverTainted,
            boolean[] argTainted,
            Set<String> familyOwners,
            Map<MethodKey, MethodModel> methodsByKey,
            Set<MethodKey> taintedReturns,
            Set<String> constraintAnnotationInternals,
            Map<String, JavaClass> byInternalName,
            Map<String, List<JavaClass>> concreteImpls,
            Map<String, ClassModel> classModels,
            Map<MethodKey, Boolean> constantRulesCache,
            Set<MethodKey> checkingRules) {
        if (owner.equals("java/util/Optional")) {
            return switch (name) {
                case "of", "ofNullable" -> argTainted.length >= 1 && argTainted[0];
                case "get", "orElseThrow", "filter" -> receiverTainted;
                case "orElse", "orElseGet", "map", "flatMap" ->
                    receiverTainted || (argTainted.length >= 1 && argTainted[0]);
                case "empty" -> false;
                default -> isStringOrObject(returnTypeDesc);
            };
        }
        if (owner.equals("java/util/Objects")) {
            return switch (name) {
                case "requireNonNull" -> argTainted.length >= 1 && argTainted[0];
                case "requireNonNullElse", "requireNonNullElseGet" ->
                    (argTainted.length >= 1 && argTainted[0]) || (argTainted.length >= 2 && argTainted[1]);
                default -> isStringOrObject(returnTypeDesc);
            };
        }
        if (familyOwners.contains(owner)) {
            var key = new MethodKey(owner, name, descriptor);
            if (methodsByKey.containsKey(key)) {
                return taintedReturns.contains(key);
            }
            if (constraintAnnotationInternals.contains(owner)) {
                return false;
            }
            return isStringOrObject(returnTypeDesc);
        }
        if (!isStringOrObject(returnTypeDesc)) {
            return false;
        }
        if ((owner.equals("jakarta/validation/ConstraintValidatorContext")
                        && name.equals("getDefaultConstraintMessageTemplate"))
                || (owner.equals(VIOLATIONS_INTERNAL) && name.equals("defaultMessage"))
                || constraintAnnotationInternals.contains(owner)) {
            return false;
        }
        var ownerClass = byInternalName.get(owner);
        if (ownerClass != null
                && ownerClass.getSimpleName().endsWith("Rules")
                && isVerifiedConstantRulesMethod(
                        new MethodKey(owner, name, descriptor),
                        constraintAnnotationInternals,
                        byInternalName,
                        concreteImpls,
                        classModels,
                        constantRulesCache,
                        checkingRules)) {
            return false;
        }
        return true;
    }

    private static boolean isStringOrObject(String descriptor) {
        return descriptor.equals("Ljava/lang/String;") || descriptor.equals("Ljava/lang/Object;");
    }

    private static boolean isVerifiedConstantRulesMethod(
            MethodKey key,
            Set<String> constraintAnnotationInternals,
            Map<String, JavaClass> byInternalName,
            Map<String, List<JavaClass>> concreteImpls,
            Map<String, ClassModel> classModels,
            Map<MethodKey, Boolean> constantRulesCache,
            Set<MethodKey> checkingRules) {
        Boolean cached = constantRulesCache.get(key);
        if (cached != null) {
            return cached;
        }
        var impls = concreteImpls.getOrDefault(key.ownerInternal(), List.of());
        if (impls.isEmpty() || !checkingRules.add(key)) {
            return false;
        }
        try {
            for (var impl : impls) {
                var method = findMethodModel(impl, key.name(), key.descriptor(), classModels);
                if (method == null || method.code().isEmpty()) {
                    constantRulesCache.put(key, false);
                    return false;
                }
                var allParamsTainted = new BitSet();
                var type = method.methodTypeSymbol();
                int slot = method.flags().has(AccessFlag.STATIC) ? 0 : 1;
                for (int i = 0; i < type.parameterCount(); i++) {
                    allParamsTainted.set(slot);
                    slot += descriptorSlotSize(type.parameterType(i).descriptorString());
                }
                var implKey = new MethodKey(internalName(impl), key.name(), key.descriptor());
                var step = analyzeViolationTemplateTaint(
                        implKey,
                        method,
                        allParamsTainted,
                        Set.of(),
                        Map.of(),
                        Set.of(),
                        new HashSet<>(),
                        new HashMap<>(),
                        constraintAnnotationInternals,
                        byInternalName,
                        concreteImpls,
                        classModels,
                        constantRulesCache,
                        checkingRules);
                if (step.returnsTainted()) {
                    constantRulesCache.put(key, false);
                    return false;
                }
            }
            constantRulesCache.put(key, true);
            return true;
        } finally {
            checkingRules.remove(key);
        }
    }

    /**
     * Branching over {@link Investment.Type} or {@link DistributionHandling} (used by
     * {@code NonRegisteredAccount.distributions}) in {@code planning} (outside {@code .validation} and request DTOs)
     * must be an exhaustive {@code switch} covering every enum constant explicitly, never a partial {@code switch}
     * with a silent {@code default:} fallback or chained {@code if} equality checks across multiple constants.
     */
    @Test
    void planningUsesExhaustiveSwitchesOnInvestmentAndDistributionTypes() {
        JavaClasses classes = ImportedClasses.main();
        var requestModels = RuleScopes.requestModels(classes);
        var watchedEnums = Map.of(
                internalName(classes.get(Investment.Type.class)),
                Arrays.stream(Investment.Type.values()).map(Enum::name).collect(java.util.stream.Collectors.toSet()),
                internalName(classes.get(DistributionHandling.class)),
                Arrays.stream(DistributionHandling.values())
                        .map(Enum::name)
                        .collect(java.util.stream.Collectors.toSet()));
        var byInternalName = indexByInternalName(classes);
        var classModels = new HashMap<String, ClassModel>();
        var violations = new TreeSet<String>();
        for (var javaClass : classes) {
            var pkg = javaClass.getPackageName();
            if (!pkg.startsWith(PLANNING)
                    || pkg.endsWith(".validation")
                    || javaClass.getSimpleName().endsWith("Builder")
                    || requestModels.contains(javaClass)
                    || javaClass.isEquivalentTo(Investment.Type.class)
                    || javaClass.isEquivalentTo(DistributionHandling.class)
                    || javaClass.getName().startsWith(DistributionHandling.class.getName() + "$")) {
                continue;
            }
            var model = parseClassModel(javaClass, classModels);
            for (var method : model.methods()) {
                if (method.code().isEmpty() || method.methodName().equalsString("<clinit>")) {
                    continue;
                }
                checkWatchedEnumUsageInMethod(
                        javaClass.getName() + "." + method.methodName().stringValue(),
                        method.code().get(),
                        watchedEnums,
                        byInternalName,
                        classModels,
                        violations);
            }
        }
        assertThat(violations)
                .as(
                        "non-exhaustive switches or chained if-checks on Investment.Type / DistributionHandling in planning")
                .isEmpty();
    }

    private sealed interface EnumSlotTag {
        record Constant(String enumInternal, String constantName) implements EnumSlotTag {}

        record Ordinal(String enumInternal) implements EnumSlotTag {}

        record SwitchMap(String mapOwnerInternal, String enumInternal) implements EnumSlotTag {}

        record MappedOrdinal(String mapOwnerInternal, String enumInternal) implements EnumSlotTag {}
    }

    /**
     * CFG-aware forward pass tracking {@link EnumSlotTag} sets across both operand stack and local variable slots so
     * branches/ternaries keep stack depths aligned and local aliases (e.g. {@code var x = Investment.Type.CASH;})
     * preserve their constant tags.
     */
    private static void checkWatchedEnumUsageInMethod(
            String methodLabel,
            CodeModel code,
            Map<String, Set<String>> watchedEnums,
            Map<String, JavaClass> byInternalName,
            Map<String, ClassModel> classModels,
            Set<String> violations) {
        var instrs = new ArrayList<Instruction>();
        var labelToPc = new HashMap<Label, Integer>();
        var catches = new ArrayList<ExceptionCatch>();
        for (var element : code.elementList()) {
            if (element instanceof LabelTarget lt) {
                labelToPc.put(lt.label(), instrs.size());
            } else if (element instanceof Instruction ins) {
                instrs.add(ins);
            } else if (element instanceof ExceptionCatch ec) {
                catches.add(ec);
            }
        }
        int n = instrs.size();
        if (n == 0) {
            return;
        }
        var localsIn = new ArrayList<@Nullable Map<Integer, Set<EnumSlotTag>>>(n);
        var stackIn = new ArrayList<@Nullable List<Set<EnumSlotTag>>>(n);
        for (int i = 0; i < n; i++) {
            localsIn.add(null);
            stackIn.add(null);
        }
        var worklist = new ArrayDeque<Integer>();
        localsIn.set(0, new HashMap<>());
        stackIn.set(0, new ArrayList<>());
        worklist.add(0);

        var comparedByEnum = new HashMap<String, Set<String>>();
        while (!worklist.isEmpty()) {
            int pc = worklist.removeFirst();
            var entryLocals = localsIn.get(pc);
            var entryStack = stackIn.get(pc);
            if (entryLocals == null || entryStack == null) {
                continue;
            }
            var locals = new HashMap<>(entryLocals);
            var stack = new ArrayList<>(entryStack);
            var ins = instrs.get(pc);

            for (var ec : catches) {
                Integer start = labelToPc.get(ec.tryStart());
                Integer end = labelToPc.get(ec.tryEnd());
                Integer handler = labelToPc.get(ec.handler());
                if (start != null && end != null && handler != null && pc >= start && pc < end && handler < n) {
                    mergeSetState(handler, locals, List.of(Set.<EnumSlotTag>of()), localsIn, stackIn, worklist);
                }
            }

            switch (ins) {
                case FieldInstruction fi -> {
                    int fSize = descriptorSlotSize(fi.field().type().stringValue());
                    String fOwner = fi.owner().asInternalName();
                    String fName = fi.field().name().stringValue();
                    switch (fi.opcode()) {
                        case GETSTATIC -> {
                            Set<EnumSlotTag> tags = Set.of();
                            if (watchedEnums.containsKey(fOwner)
                                    && watchedEnums.get(fOwner).contains(fName)) {
                                tags = Set.of(new EnumSlotTag.Constant(fOwner, fName));
                            } else if (fName.startsWith("$SwitchMap$")) {
                                String matched = watchedEnumFromSwitchMapField(fName, watchedEnums.keySet());
                                if (matched != null) {
                                    tags = Set.of(new EnumSlotTag.SwitchMap(fOwner, matched));
                                }
                            }
                            pushSlotSet(stack, tags, fSize);
                        }
                        case PUTSTATIC -> popSlotSets(stack, fSize);
                        case GETFIELD -> {
                            popSlotSets(stack, 1);
                            pushSlotSet(stack, Set.of(), fSize);
                        }
                        case PUTFIELD -> popSlotSets(stack, fSize + 1);
                        default -> {}
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case InvokeInstruction inv -> {
                    var desc = inv.typeSymbol();
                    int totalArgSlots = 0;
                    for (int i = 0; i < desc.parameterCount(); i++) {
                        totalArgSlots +=
                                descriptorSlotSize(desc.parameterType(i).descriptorString());
                    }
                    boolean isStatic = inv.opcode() == Opcode.INVOKESTATIC;
                    int popSlots = totalArgSlots + (isStatic ? 0 : 1);
                    String owner = inv.owner().asInternalName();
                    String mName = inv.name().stringValue();
                    if (mName.equals("equals")
                            && ((owner.equals("java/util/Objects") && desc.parameterCount() == 2)
                                    || (!isStatic && desc.parameterCount() == 1))) {
                        recordComparedConstants(stack, popSlots, comparedByEnum);
                    }
                    Set<EnumSlotTag> retTags = Set.of();
                    if (!isStatic
                            && mName.equals("ordinal")
                            && desc.parameterCount() == 0
                            && watchedEnums.containsKey(owner)) {
                        retTags = Set.of(new EnumSlotTag.Ordinal(owner));
                    }
                    popSlotSets(stack, popSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        pushSlotSet(stack, retTags, retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case InvokeDynamicInstruction indy -> {
                    var desc = indy.typeSymbol();
                    int totalArgSlots = 0;
                    for (int i = 0; i < desc.parameterCount(); i++) {
                        totalArgSlots +=
                                descriptorSlotSize(desc.parameterType(i).descriptorString());
                    }
                    if (indy.bootstrapMethod().owner().equals(SWITCH_BOOTSTRAPS)
                            && indy.bootstrapMethod().methodName().equals("enumSwitch")
                            && desc.parameterCount() >= 1) {
                        String switched = classDescInternalName(desc.parameterType(0));
                        if (switched != null && watchedEnums.containsKey(switched)) {
                            var expected = watchedEnums.get(switched);
                            var covered = new HashSet<String>();
                            for (var arg : indy.bootstrapArgs()) {
                                if (arg instanceof String label && expected.contains(label)) {
                                    covered.add(label);
                                }
                            }
                            if (covered.size() < expected.size()) {
                                var missing = new TreeSet<>(expected);
                                missing.removeAll(covered);
                                violations.add(methodLabel + " switches non-exhaustively over "
                                        + switched.replace('/', '.') + " (missing " + missing + ")");
                            }
                        }
                    } else if (indy.bootstrapMethod().owner().equals(LAMBDA_METAFACTORY)) {
                        boolean isEqualsRef = indy.bootstrapArgs().stream()
                                .filter(DirectMethodHandleDesc.class::isInstance)
                                .map(DirectMethodHandleDesc.class::cast)
                                .anyMatch(dmh -> dmh.methodName().equals("equals"));
                        if (isEqualsRef) {
                            recordComparedConstants(stack, totalArgSlots, comparedByEnum);
                        }
                    }
                    popSlotSets(stack, totalArgSlots);
                    int retSlots = descriptorSlotSize(desc.returnType().descriptorString());
                    if (retSlots > 0) {
                        pushSlotSet(stack, Set.of(), retSlots);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ArrayLoadInstruction ali -> {
                    Set<EnumSlotTag> retTags = Set.of();
                    if (ali.opcode() == Opcode.IALOAD && stack.size() >= 2) {
                        var arrTags = stack.get(stack.size() - 2);
                        var idxTags = stack.get(stack.size() - 1);
                        var mapped = new LinkedHashSet<EnumSlotTag>();
                        for (var tag : arrTags) {
                            if (tag instanceof EnumSlotTag.SwitchMap sm) {
                                mapped.add(new EnumSlotTag.MappedOrdinal(sm.mapOwnerInternal(), sm.enumInternal()));
                            }
                        }
                        if (mapped.isEmpty()) {
                            for (var tag : idxTags) {
                                if (tag instanceof EnumSlotTag.Ordinal ord) {
                                    mapped.add(new EnumSlotTag.Ordinal(ord.enumInternal()));
                                }
                            }
                        }
                        if (!mapped.isEmpty()) {
                            retTags = Set.copyOf(mapped);
                        }
                    }
                    popSlotSets(stack, 2);
                    pushSlotSet(stack, retTags, ali.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case BranchInstruction bi -> {
                    if (bi.opcode() == Opcode.IF_ACMPEQ || bi.opcode() == Opcode.IF_ACMPNE) {
                        recordComparedConstants(stack, 2, comparedByEnum);
                    }
                    int popped = switch (bi.opcode()) {
                        case GOTO, GOTO_W -> 0;
                        case IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE, IF_ICMPGT, IF_ICMPLE, IF_ACMPEQ, IF_ACMPNE ->
                            2;
                        default -> 1;
                    };
                    popSlotSets(stack, popped);
                    Integer target = labelToPc.get(bi.target());
                    if (target != null && target < n) {
                        mergeSetState(target, locals, stack, localsIn, stackIn, worklist);
                    }
                    if (bi.opcode() != Opcode.GOTO && bi.opcode() != Opcode.GOTO_W && pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case TableSwitchInstruction tsi -> {
                    var topTags = stack.isEmpty() ? Set.<EnumSlotTag>of() : stack.getLast();
                    popSlotSets(stack, 1);
                    int nonDefaultCases = (int) tsi.cases().stream()
                            .filter(c -> !c.target().equals(tsi.defaultTarget()))
                            .count();
                    for (var tag : topTags) {
                        checkSwitchExhaustive(
                                methodLabel,
                                tag,
                                nonDefaultCases,
                                watchedEnums,
                                byInternalName,
                                classModels,
                                violations);
                    }
                    Integer def = labelToPc.get(tsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeSetState(def, locals, stack, localsIn, stackIn, worklist);
                    }
                    for (var c : tsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeSetState(t, locals, stack, localsIn, stackIn, worklist);
                        }
                    }
                }
                case LookupSwitchInstruction lsi -> {
                    var topTags = stack.isEmpty() ? Set.<EnumSlotTag>of() : stack.getLast();
                    popSlotSets(stack, 1);
                    int nonDefaultCases = (int) lsi.cases().stream()
                            .filter(c -> !c.target().equals(lsi.defaultTarget()))
                            .count();
                    for (var tag : topTags) {
                        checkSwitchExhaustive(
                                methodLabel,
                                tag,
                                nonDefaultCases,
                                watchedEnums,
                                byInternalName,
                                classModels,
                                violations);
                    }
                    Integer def = labelToPc.get(lsi.defaultTarget());
                    if (def != null && def < n) {
                        mergeSetState(def, locals, stack, localsIn, stackIn, worklist);
                    }
                    for (var c : lsi.cases()) {
                        Integer t = labelToPc.get(c.target());
                        if (t != null && t < n) {
                            mergeSetState(t, locals, stack, localsIn, stackIn, worklist);
                        }
                    }
                }
                case LoadInstruction li -> {
                    var tags = locals.getOrDefault(li.slot(), Set.of());
                    pushSlotSet(stack, tags, li.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case StoreInstruction si -> {
                    int size = si.typeKind().slotSize();
                    var tags = size == 1 && !stack.isEmpty() ? stack.getLast() : Set.<EnumSlotTag>of();
                    popSlotSets(stack, size);
                    if (tags.isEmpty()) {
                        locals.remove(si.slot());
                    } else {
                        locals.put(si.slot(), tags);
                    }
                    if (size == 2) {
                        locals.remove(si.slot() + 1);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ConstantInstruction ci -> {
                    pushSlotSet(stack, Set.of(), ci.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case StackInstruction si -> {
                    applyStackSetOp(si.opcode(), stack);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case NewObjectInstruction _ -> {
                    pushSlotSet(stack, Set.of(), 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case NewPrimitiveArrayInstruction _, NewReferenceArrayInstruction _ -> {
                    popSlotSets(stack, 1);
                    pushSlotSet(stack, Set.of(), 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case NewMultiArrayInstruction nma -> {
                    popSlotSets(stack, nma.dimensions());
                    pushSlotSet(stack, Set.of(), 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case TypeCheckInstruction tc -> {
                    if (tc.opcode() == Opcode.INSTANCEOF) {
                        popSlotSets(stack, 1);
                        pushSlotSet(stack, Set.of(), 1);
                    }
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ArrayStoreInstruction asi -> {
                    popSlotSets(stack, 2 + asi.typeKind().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case OperatorInstruction oi -> {
                    applyOperatorSet(oi, stack);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ConvertInstruction ci -> {
                    popSlotSets(stack, ci.fromType().slotSize());
                    pushSlotSet(stack, Set.of(), ci.toType().slotSize());
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case MonitorInstruction _ -> {
                    popSlotSets(stack, 1);
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case IncrementInstruction _, NopInstruction _ -> {
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
                case ReturnInstruction _, ThrowInstruction _ -> {}
                default -> {
                    if (pc + 1 < n) {
                        mergeSetState(pc + 1, locals, stack, localsIn, stackIn, worklist);
                    }
                }
            }
        }
        for (var entry : comparedByEnum.entrySet()) {
            if (entry.getValue().size() >= 2) {
                violations.add(methodLabel + " chains equality checks on "
                        + entry.getKey().replace('/', '.') + " constants " + entry.getValue()
                        + " (use an exhaustive switch)");
            }
        }
    }

    private static void recordComparedConstants(
            List<Set<EnumSlotTag>> stack, int slots, Map<String, Set<String>> comparedByEnum) {
        for (int idx = Math.max(0, stack.size() - slots); idx < stack.size(); idx++) {
            for (var tag : stack.get(idx)) {
                if (tag instanceof EnumSlotTag.Constant c) {
                    comparedByEnum
                            .computeIfAbsent(c.enumInternal(), _ -> new TreeSet<>())
                            .add(c.constantName());
                }
            }
        }
    }

    private static void checkSwitchExhaustive(
            String methodLabel,
            EnumSlotTag top,
            int caseCount,
            Map<String, Set<String>> watchedEnums,
            Map<String, JavaClass> byInternalName,
            Map<String, ClassModel> classModels,
            Set<String> violations) {
        if (top instanceof EnumSlotTag.Ordinal ord) {
            int expected = watchedEnums.get(ord.enumInternal()).size();
            if (caseCount < expected) {
                violations.add(methodLabel + " switches non-exhaustively over "
                        + ord.enumInternal().replace('/', '.') + " (" + caseCount + " of " + expected + " constants)");
            }
        } else if (top instanceof EnumSlotTag.MappedOrdinal mapped) {
            var expected = watchedEnums.get(mapped.enumInternal());
            var mapClass = byInternalName.get(mapped.mapOwnerInternal());
            if (mapClass != null) {
                var mappedConstants =
                        switchMapConstants(parseClassModel(mapClass, classModels), mapped.enumInternal(), expected);
                if (mappedConstants.size() < expected.size()) {
                    var missing = new TreeSet<>(expected);
                    missing.removeAll(mappedConstants);
                    violations.add(methodLabel + " switches non-exhaustively over "
                            + mapped.enumInternal().replace('/', '.') + " (missing " + missing + ")");
                } else if (caseCount < expected.size()) {
                    violations.add(methodLabel + " switches non-exhaustively over "
                            + mapped.enumInternal().replace('/', '.') + " (" + caseCount + " of " + expected.size()
                            + " constants)");
                }
            }
        }
    }

    private static Set<String> switchMapConstants(
            ClassModel switchMapClass, String enumInternal, Set<String> enumConstants) {
        var found = new HashSet<String>();
        for (var m : switchMapClass.methods()) {
            if (!m.methodName().equalsString("<clinit>") || m.code().isEmpty()) {
                continue;
            }
            for (var element : m.code().get().elementList()) {
                if (element instanceof FieldInstruction fi
                        && fi.opcode() == Opcode.GETSTATIC
                        && fi.owner().asInternalName().equals(enumInternal)) {
                    String name = fi.field().name().stringValue();
                    if (enumConstants.contains(name)) {
                        found.add(name);
                    }
                }
            }
        }
        return found;
    }

    private static @Nullable String watchedEnumFromSwitchMapField(String fieldName, Set<String> watchedEnumInternals) {
        for (var enumInternal : watchedEnumInternals) {
            String mangled = enumInternal.replace('/', '$');
            if (fieldName.equals("$SwitchMap$" + mangled)) {
                return enumInternal;
            }
        }
        return null;
    }

    private static <T> Set<T> unionSets(Set<T> a, Set<T> b) {
        if (a.isEmpty()) {
            return b;
        }
        if (b.isEmpty() || a.containsAll(b)) {
            return a;
        }
        if (b.containsAll(a)) {
            return b;
        }
        var merged = new LinkedHashSet<T>(a);
        merged.addAll(b);
        return Set.copyOf(merged);
    }

    private static <T> void mergeSetState(
            int target,
            Map<Integer, Set<T>> locals,
            List<Set<T>> stack,
            List<@Nullable Map<Integer, Set<T>>> localsIn,
            List<@Nullable List<Set<T>>> stackIn,
            ArrayDeque<Integer> worklist) {
        var prevLocals = localsIn.get(target);
        var prevStack = stackIn.get(target);
        if (prevLocals == null || prevStack == null) {
            localsIn.set(target, new HashMap<>(locals));
            stackIn.set(target, new ArrayList<>(stack));
            worklist.add(target);
            return;
        }
        boolean changed = false;
        for (var entry : locals.entrySet()) {
            var incoming = entry.getValue();
            if (incoming.isEmpty()) {
                continue;
            }
            var existing = prevLocals.getOrDefault(entry.getKey(), Set.of());
            var merged = unionSets(existing, incoming);
            if (merged.size() > existing.size()) {
                prevLocals.put(entry.getKey(), merged);
                changed = true;
            }
        }
        int common = Math.min(prevStack.size(), stack.size());
        for (int i = 0; i < common; i++) {
            var existing = prevStack.get(i);
            var merged = unionSets(existing, stack.get(i));
            if (merged.size() > existing.size()) {
                prevStack.set(i, merged);
                changed = true;
            }
        }
        if (changed) {
            worklist.add(target);
        }
    }

    private static <T> void pushSlotSet(List<Set<T>> stack, Set<T> tags, int slots) {
        for (int i = 0; i < slots; i++) {
            stack.add(i == 0 ? tags : Set.of());
        }
    }

    private static <T> void popSlotSets(List<Set<T>> stack, int slots) {
        for (int i = 0; i < slots && !stack.isEmpty(); i++) {
            stack.removeLast();
        }
    }

    private static <T> void applyStackSetOp(Opcode op, List<Set<T>> stack) {
        int sp = stack.size();
        if (sp == 0) {
            return;
        }
        switch (op) {
            case POP -> popSlotSets(stack, 1);
            case POP2 -> popSlotSets(stack, 2);
            case DUP -> stack.add(stack.getLast());
            case DUP_X1 -> {
                if (sp >= 2) {
                    var v1 = stack.get(sp - 1);
                    stack.add(sp - 2, v1);
                }
            }
            case DUP_X2 -> {
                if (sp >= 3) {
                    var v1 = stack.get(sp - 1);
                    stack.add(sp - 3, v1);
                }
            }
            case DUP2 -> {
                if (sp >= 2) {
                    var v2 = stack.get(sp - 2);
                    var v1 = stack.get(sp - 1);
                    stack.add(v2);
                    stack.add(v1);
                }
            }
            case DUP2_X1 -> {
                if (sp >= 3) {
                    var v2 = stack.get(sp - 2);
                    var v1 = stack.get(sp - 1);
                    stack.add(sp - 3, v1);
                    stack.add(sp - 3, v2);
                }
            }
            case DUP2_X2 -> {
                if (sp >= 4) {
                    var v2 = stack.get(sp - 2);
                    var v1 = stack.get(sp - 1);
                    stack.add(sp - 4, v1);
                    stack.add(sp - 4, v2);
                }
            }
            case SWAP -> {
                if (sp >= 2) {
                    var v1 = stack.get(sp - 1);
                    var v2 = stack.get(sp - 2);
                    stack.set(sp - 1, v2);
                    stack.set(sp - 2, v1);
                }
            }
            default -> {}
        }
    }

    private static <T> void applyOperatorSet(OperatorInstruction oi, List<Set<T>> stack) {
        int size = oi.typeKind().slotSize();
        switch (oi.opcode()) {
            case INEG, LNEG, FNEG, DNEG -> {
                popSlotSets(stack, size);
                pushSlotSet(stack, Set.of(), size);
            }
            case ARRAYLENGTH -> {
                popSlotSets(stack, 1);
                pushSlotSet(stack, Set.of(), 1);
            }
            case LSHL, LSHR, LUSHR -> {
                popSlotSets(stack, 3);
                pushSlotSet(stack, Set.of(), 2);
            }
            case LCMP, DCMPL, DCMPG -> {
                popSlotSets(stack, 4);
                pushSlotSet(stack, Set.of(), 1);
            }
            case FCMPL, FCMPG -> {
                popSlotSets(stack, 2);
                pushSlotSet(stack, Set.of(), 1);
            }
            default -> {
                popSlotSets(stack, size * 2);
                pushSlotSet(stack, Set.of(), size);
            }
        }
    }

    private static Class<?> load(String descriptor) {
        String name = descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
        try {
            return Class.forName(name, false, ConventionRulesTest.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
