package com.jagsits.financial;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.apache.commons.lang3.StringUtils.join;
import static org.apache.commons.lang3.StringUtils.split;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import java.lang.ref.SoftReference;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Canonical package roots, top-level areas, calculator/planning vertical lists, and structural DTO classifiers shared
 * across all rule tests. Guarded for completeness by
 * {@link ArchitectureRulesTest#everyMainPackageIsClassifiedInRuleScopes()}.
 */
final class RuleScopes {

    static final String BASE = "com.jagsits.financial";
    static final String COMMON = BASE + ".common";
    static final String APP = BASE + ".app";
    static final String PLANNING = BASE + ".planning";
    static final String ESTATE = BASE + ".estate";
    static final String ACCOUNTING = BASE + ".accounting";
    static final String SPECIFICATION = BASE + "..specification..";

    static final List<String> SHARED_CALCULATOR_AREAS = List.of("payroll", "capital", "hst", "realty");

    static final List<String> CALCULATOR_AREAS = Stream.concat(
                    SHARED_CALCULATOR_AREAS.stream(), Stream.of("personal", "corporate", "estate"))
            .toList();

    static final Set<String> ALL_TOP_LEVEL_AREAS = Stream.concat(
                    Stream.of("common", "app", "planning", "accounting"), CALCULATOR_AREAS.stream())
            .collect(toUnmodifiableSet());

    static final String[] ALL_CALCULATOR_PACKAGES =
            CALCULATOR_AREAS.stream().map(area -> BASE + "." + area + "..").toArray(String[]::new);

    static final String[] ALL_CALCULATOR_AND_ACCOUNTING_PACKAGES =
            ArrayUtils.add(ALL_CALCULATOR_PACKAGES, ACCOUNTING + "..");

    static final String[] CALCULATOR_TEST_PACKAGES = ArrayUtils.add(ALL_CALCULATOR_PACKAGES, COMMON + "..");

    static final String[] CALCULATOR_AND_ACCOUNTING_TEST_PACKAGES =
            ArrayUtils.add(CALCULATOR_TEST_PACKAGES, ACCOUNTING + "..");

    static final List<String> CALCULATOR_VERTICALS = Stream.concat(
                    SHARED_CALCULATOR_AREAS.stream().map(area -> BASE + "." + area),
                    Stream.of(
                            ESTATE,
                            BASE + ".corporate.tax",
                            BASE + ".corporate.association",
                            BASE + ".personal.tax",
                            BASE + ".personal.benefit.child",
                            BASE + ".personal.benefit.cpp",
                            BASE + ".personal.benefit.credit",
                            BASE + ".personal.benefit.oas",
                            BASE + ".personal.benefit.payment",
                            BASE + ".personal.registered",
                            BASE + ".personal.attribution",
                            BASE + ".personal.shareholder",
                            BASE + ".personal.tosi"))
            .toList();

    static final String[] NON_ESTATE_CALCULATOR_PACKAGES = CALCULATOR_VERTICALS.stream()
            .filter(vertical -> !vertical.equals(ESTATE))
            .map(vertical -> vertical + "..")
            .toArray(String[]::new);

    static final List<String> SHARED_PLANNING_VERTICALS = List.of(
            "common",
            "person",
            "account",
            "investment",
            "budget",
            "business",
            "property",
            "debt",
            "insurance",
            "flow",
            "event",
            "funding",
            "stress",
            "trust");

    static final List<String> PLANNING_ORCHESTRATION_VERTICALS =
            List.of("projection", "optimization", "simulation", "shareholder");

    static final String[] SHARED_PACKAGES = Stream.of(
                    Stream.of(COMMON + ".."),
                    SHARED_CALCULATOR_AREAS.stream().map(area -> BASE + "." + area + ".."),
                    SHARED_PLANNING_VERTICALS.stream().map(v -> PLANNING + "." + v + ".."))
            .flatMap(identity())
            .toArray(String[]::new);

    static final String[] PERSONAL_PACKAGES = {BASE + ".personal..", PLANNING + ".household.."};

    static final String[] CORPORATE_PACKAGES = {BASE + ".corporate..", PLANNING + ".corporation.."};

    private static final List<String> CALCULATOR_AREA_ROOTS =
            CALCULATOR_AREAS.stream().map(area -> BASE + "." + area).toList();

    private static final Set<String> NON_RESPONSE_MODELS = Set.of(
            BASE + ".corporate.tax.CorporateTaxYear",
            BASE + ".corporate.tax.WindUpYear",
            BASE + ".corporate.tax.Opening",
            BASE + ".personal.tax.PersonalTaxEngine$HouseholdYear",
            PLANNING + ".household.projector.AccountSimulation$AccountsYear");

    private static @Nullable SoftReference<CachedModels> modelsCache;

    private RuleScopes() {}

    /**
     * The vertical a package belongs to: an area's vertical ({@code personal.tax}, {@code corporate.tax},
     * {@code planning.projection}; under {@code personal.benefit}, {@code personal.benefit.cpp}; under the plan's
     * household and corporation, {@code planning.household.drawdown}), a sub-package of {@code common}
     * ({@code common.id}), or a top-level package ({@code payroll}, {@code hst}, {@code estate}).
     */
    static String vertical(String packageName) {
        List<String> segments = List.of(split(Strings.CS.removeStart(packageName, BASE + "."), '.'));
        boolean nested = segments.size() > 1
                && switch (segments.getFirst()) {
                    case "personal" -> segments.get(1).equals("benefit");
                    case "planning" ->
                        segments.get(1).equals("household") || segments.get(1).equals("corporation");
                    default -> false;
                };
        int depth = switch (segments.getFirst()) {
            case "personal", "corporate", "common", "planning", "accounting" -> nested ? 3 : 2;
            default -> 1;
        };
        return BASE + "." + join(segments.subList(0, Math.min(depth, segments.size())), '.');
    }

    static boolean isInPackage(String packageName, String root) {
        return packageName.equals(root) || packageName.startsWith(root + ".");
    }

    static boolean isInCalculatorArea(JavaClass c) {
        String pkg = c.getPackageName();
        for (String root : CALCULATOR_AREA_ROOTS) {
            if (isInPackage(pkg, root)) {
                return true;
            }
        }
        return false;
    }

    static boolean isCalculatorInterface(JavaClass c) {
        return c.isInterface() && c.isAssignableTo(Calculator.class) && !c.isEquivalentTo(Calculator.class);
    }

    static boolean inApplication(JavaClass c) {
        return c.getPackageName().startsWith(BASE + ".");
    }

    static JavaClass elementType(JavaClass c) {
        return c.isArray() ? c.getBaseComponentType() : c;
    }

    /**
     * Request DTOs and every application type transitively reachable from them through non-static, non-ignored fields,
     * supertypes, and polymorphic {@code @JsonTypeInfo}/{@code @JsonSubTypes} subtypes.
     */
    static Set<JavaClass> requestModels(JavaClasses classes) {
        return cachedModels(classes).requests();
    }

    /**
     * Response DTOs derived structurally from {@link Warned} implementations, {@code @PostMapping} return types, and
     * {@link Calculator} interface return types, plus their transitively referenced DTOs (excluding request types,
     * {@code *Elections}, {@code *Policy}, {@link ReferenceFile}s, and {@link #NON_RESPONSE_MODELS}).
     */
    static Set<JavaClass> responseModels(JavaClasses classes) {
        return cachedModels(classes).responses();
    }

    static Set<JavaClass> requestAndResponseModels(JavaClasses classes) {
        return cachedModels(classes).requestsAndResponses();
    }

    private static synchronized CachedModels cachedModels(JavaClasses classes) {
        var cached = modelsCache == null ? null : modelsCache.get();
        if (cached != null && cached.classesRef().refersTo(classes)) {
            return cached;
        }
        var requests = computeRequestModels(classes);
        var responses = computeResponseModels(classes, requests);
        var all = new HashSet<>(requests);
        all.addAll(responses);
        cached = new CachedModels(new WeakReference<>(classes), requests, responses, Set.copyOf(all));
        modelsCache = new SoftReference<>(cached);
        return cached;
    }

    private static Set<JavaClass> computeRequestModels(JavaClasses classes) {
        var queue = new ArrayDeque<JavaClass>();
        var seen = new HashSet<JavaClass>();
        for (var c : classes) {
            if (!inApplication(c) || c.isEnum() || c.getSimpleName().endsWith("Builder")) {
                continue;
            }
            if (!c.isInterface() && hasEnclosingNameEndingWith(c, "Request") && seen.add(c)) {
                queue.add(c);
            }
            if (c.isAnnotatedWith(RestController.class)) {
                for (var method : c.getMethods()) {
                    if (!method.isAnnotatedWith(PostMapping.class)) {
                        continue;
                    }
                    for (var param : method.getParameterTypes()) {
                        for (var raw : param.getAllInvolvedRawTypes()) {
                            var elem = elementType(raw);
                            if (inApplication(elem)
                                    && !elem.isEnum()
                                    && !elem.getSimpleName().endsWith("Builder")
                                    && seen.add(elem)) {
                                queue.add(elem);
                            }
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
                    var elem = elementType(raw);
                    if (inApplication(elem)
                            && !elem.isEnum()
                            && !elem.getSimpleName().endsWith("Builder")
                            && seen.add(elem)) {
                        queue.add(elem);
                    }
                }
            }
            cur.getRawSuperclass()
                    .filter(s -> inApplication(s) && !s.isEnum() && seen.add(s))
                    .ifPresent(queue::add);
            if (cur.isAnnotatedWith(JsonTypeInfo.class) || cur.isAnnotatedWith(JsonSubTypes.class)) {
                for (var sub : cur.getSubclasses()) {
                    if (inApplication(sub)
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

    private static Set<JavaClass> computeResponseModels(JavaClasses classes, Set<JavaClass> requests) {
        var queue = new ArrayDeque<JavaClass>();
        var seen = new HashSet<JavaClass>();
        for (var c : classes) {
            if (c.isAssignableTo(Warned.class)
                    && !c.isEquivalentTo(Warned.class)
                    && !isExcludedFromResponseModels(c, requests)
                    && seen.add(c)) {
                queue.add(c);
            }
            if (c.isAnnotatedWith(RestController.class)) {
                for (var method : c.getMethods()) {
                    if (!method.isAnnotatedWith(PostMapping.class)) {
                        continue;
                    }
                    var ret = elementType(method.getRawReturnType());
                    if (!isExcludedFromResponseModels(ret, requests) && seen.add(ret)) {
                        queue.add(ret);
                    }
                }
            }
            if (isCalculatorInterface(c)) {
                for (var method : c.getMethods()) {
                    if (!method.getModifiers().contains(JavaModifier.PUBLIC)) {
                        continue;
                    }
                    var ret = elementType(method.getRawReturnType());
                    if (!isInPackage(ret.getPackageName(), COMMON)
                            && !isExcludedFromResponseModels(ret, requests)
                            && seen.add(ret)) {
                        queue.add(ret);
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
                    var elem = elementType(raw);
                    if (!isExcludedFromResponseModels(elem, requests) && seen.add(elem)) {
                        queue.add(elem);
                    }
                }
            }
            cur.getRawSuperclass()
                    .filter(s -> !isExcludedFromResponseModels(s, requests) && seen.add(s))
                    .ifPresent(queue::add);
            if (!isInPackage(cur.getPackageName(), COMMON)
                    && (cur.isInterface()
                            || cur.isAnnotatedWith(JsonTypeInfo.class)
                            || cur.isAnnotatedWith(JsonSubTypes.class))) {
                for (var sub : cur.getSubclasses()) {
                    if (!isExcludedFromResponseModels(sub, requests) && seen.add(sub)) {
                        queue.add(sub);
                    }
                }
            }
        }
        return Set.copyOf(seen);
    }

    private static boolean isExcludedFromResponseModels(JavaClass c, Set<JavaClass> requests) {
        if (!inApplication(c)
                || NON_RESPONSE_MODELS.contains(c.getName())
                || c.isEnum()
                || c.getSimpleName().endsWith("Builder")
                || c.isAssignableTo(ReferenceFile.class)
                || requests.contains(c)) {
            return true;
        }
        return hasEnclosingNameEndingWith(c, "Request")
                || hasEnclosingNameEndingWith(c, "Elections")
                || hasEnclosingNameEndingWith(c, "Policy");
    }

    private static boolean hasEnclosingNameEndingWith(JavaClass c, String suffix) {
        for (var at = c; at != null; at = at.getEnclosingClass().orElse(null)) {
            if (at.getSimpleName().endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private record CachedModels(
            WeakReference<JavaClasses> classesRef,
            Set<JavaClass> requests,
            Set<JavaClass> responses,
            Set<JavaClass> requestsAndResponses) {}
}
