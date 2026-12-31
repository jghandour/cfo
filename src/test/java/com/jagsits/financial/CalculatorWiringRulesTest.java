package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.BASE;
import static com.jagsits.financial.RuleScopes.ESTATE;
import static com.jagsits.financial.RuleScopes.PLANNING;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Reflects over every downstream calculator {@code *Request} type constructed by {@code planning} and by composite
 * calculators ({@code estate}, {@code corporate.tax}, {@code personal.tax}, {@code personal.benefit.oas},
 * {@code payroll}) and verifies every field on each constructed request DTO is either set by the caller, forwarded
 * untouched via {@code toBuilder()} or canonical constructor, or declared in {@code src/main/resources/scope/*.json}
 * {@code unwiredFields} (docs/testing.md, Structural rules).
 */
@Tag("rules")
class CalculatorWiringRulesTest {

    private static final List<String> COMPOSITE_PACKAGES = List.of(
            ESTATE, BASE + ".corporate.tax", BASE + ".personal.tax", BASE + ".personal.benefit.oas", BASE + ".payroll");

    /**
     * Every downstream calculator {@code *Request} field (and nested request DTO field) constructed by {@code planning}
     * is wired or explicitly listed in {@code scope/*.json} {@code unwiredFields}.
     */
    @Test
    void planningWiresEveryDownstreamCalculatorRequestField() throws IOException {
        var classes = ImportedClasses.main();
        var scoped = ScopeRulesTest.allUnwiredFields();
        var callers = classes.stream()
                .filter(c -> c.getPackageName().startsWith(PLANNING))
                .toList();
        var violations = checkCallerWiring("planning", callers, classes, scoped, c -> isCalculatorRequestType(c));
        assertThat(violations)
                .as("unwired downstream calculator request fields in planning")
                .isEmpty();
    }

    /**
     * Every downstream calculator {@code *Request} field constructed by a composite calculator package
     * ({@code estate}, {@code corporate.tax}, {@code personal.tax}, {@code personal.benefit.oas}, {@code payroll})
     * for another calculator is wired or explicitly listed in {@code scope/*.json} {@code unwiredFields}.
     */
    @Test
    void compositeCalculatorsWireEveryDownstreamRequestField() throws IOException {
        var classes = ImportedClasses.main();
        var scoped = ScopeRulesTest.allUnwiredFields();
        var violations = new TreeSet<String>();
        for (var pkg : COMPOSITE_PACKAGES) {
            var callers = classes.stream()
                    .filter(c -> RuleScopes.isInPackage(c.getPackageName(), pkg))
                    .toList();
            var label = pkg.substring(BASE.length() + 1);
            violations.addAll(checkCallerWiring(
                    label,
                    callers,
                    classes,
                    scoped,
                    c -> isCalculatorRequestType(c) && !RuleScopes.isInPackage(c.getPackageName(), pkg)));
        }
        assertThat(violations)
                .as("unwired downstream calculator request fields in composite calculators")
                .isEmpty();
    }

    /**
     * Every downstream calculator {@code *Request} built by {@code planning} goes through one
     * {@code <Calculator>Requests} mapper class rather than being built inline across books and projectors
     * (docs/testing.md, Structural rules).
     */
    @Test
    void planningBuildsEachCalculatorRequestInOneSeam() {
        var classes = ImportedClasses.main();
        var buildersByRequest = new TreeMap<String, Set<String>>();
        for (var caller : classes) {
            if (!caller.getPackageName().startsWith(PLANNING)) {
                continue;
            }
            var topCaller = topLevelName(caller);
            for (var call : caller.getMethodCallsFromSelf()) {
                var target = call.getTargetOwner();
                if (call.getName().equals("builder") && isCalculatorRequestType(target)) {
                    buildersByRequest
                            .computeIfAbsent(target.getName(), _ -> new TreeSet<>())
                            .add(topCaller);
                }
            }
            for (var ctor : caller.getConstructorCallsFromSelf()) {
                var target = ctor.getTargetOwner();
                if (isCalculatorRequestType(target)) {
                    buildersByRequest
                            .computeIfAbsent(target.getName(), _ -> new TreeSet<>())
                            .add(topCaller);
                }
            }
        }
        var violations = new TreeSet<String>();
        for (var entry : buildersByRequest.entrySet()) {
            var request = entry.getKey();
            var builders = entry.getValue();
            for (var builder : builders) {
                var simple = builder.substring(builder.lastIndexOf('.') + 1);
                if (!simple.endsWith("Requests")) {
                    violations.add(request + " built inline by " + builder);
                }
            }
            var requestMappers = builders.stream()
                    .filter(b -> b.substring(b.lastIndexOf('.') + 1).endsWith("Requests"))
                    .toList();
            if (requestMappers.size() > 1) {
                violations.add(request + " built by multiple *Requests mappers: " + requestMappers);
            }
        }
        assertThat(violations)
                .as("downstream calculator requests built outside a single *Requests seam")
                .isEmpty();
    }

    private static Set<String> checkCallerWiring(
            String callerLabel,
            List<JavaClass> callers,
            JavaClasses allClasses,
            Set<String> scopedUnwired,
            java.util.function.Predicate<JavaClass> isTargetRootRequest) {
        // Track all builder methods called, toBuilder() calls, Lombok @With calls, and direct constructor calls.
        var builderMethodsCalled = new HashMap<String, Set<String>>();
        var witherFieldsCalled = new HashMap<String, Set<String>>();
        var constructedByBuilder = new HashSet<String>();
        var constructedByCtor = new HashSet<String>();
        var forwardedViaToBuilder = new HashSet<String>();

        for (var caller : callers) {
            for (var call : caller.getMethodCallsFromSelf()) {
                var owner = call.getTargetOwner();
                var name = call.getName();
                if (name.equals("builder")) {
                    constructedByBuilder.add(owner.getName());
                } else if (name.equals("toBuilder")) {
                    forwardedViaToBuilder.add(owner.getName());
                } else if (owner.getSimpleName().endsWith("Builder")) {
                    builderMethodsCalled
                            .computeIfAbsent(owner.getName(), _ -> new HashSet<>())
                            .add(name);
                } else if (name.startsWith("with") && name.length() > 4 && Character.isUpperCase(name.charAt(4))) {
                    var fieldName = Character.toLowerCase(name.charAt(4)) + name.substring(5);
                    witherFieldsCalled
                            .computeIfAbsent(owner.getName(), _ -> new HashSet<>())
                            .add(fieldName);
                }
            }
            for (var ctor : caller.getConstructorCallsFromSelf()) {
                constructedByCtor.add(ctor.getTargetOwner().getName());
            }
        }

        // Map called Lombok builder methods to the DTO field names they populate by inspecting each builder method's
        // own field accesses.
        var fieldsSetByBuilder = new HashMap<String, Set<String>>();
        for (var entry : builderMethodsCalled.entrySet()) {
            var builderName = entry.getKey();
            if (!allClasses.contain(builderName)) {
                continue;
            }
            var builderClass = allClasses.get(builderName);
            var dtoOpt = builderClass.getEnclosingClass();
            if (dtoOpt.isEmpty()) {
                continue;
            }
            var dtoName = dtoOpt.get().getName();
            var calledNames = entry.getValue();
            var setFields = fieldsSetByBuilder.computeIfAbsent(dtoName, _ -> new HashSet<>());
            for (var method : builderClass.getMethods()) {
                var mName = method.getName();
                if (!calledNames.contains(mName) || mName.equals("build") || mName.equals("toString")) {
                    continue;
                }
                setFields.add(method.getName());
                for (var access : method.getFieldAccesses()) {
                    if (access.getTargetOwner().equals(builderClass)) {
                        var targetField = access.getName();
                        int dollar = targetField.indexOf('$');
                        setFields.add(dollar >= 0 ? targetField.substring(0, dollar) : targetField);
                    }
                }
            }
        }

        // Collect DTO types directly carried by this caller's own *Request classes (e.g., SharesAtDeathRequest carries
        // CorporateTaxYear and WindUpYear directly and forwards them via toBuilder(), even when a helper also builds
        // a minimal shell like NewCo via builder()).
        var callerRequestFieldTypes = new HashSet<String>();
        var reqQueue = new ArrayDeque<JavaClass>();
        for (var caller : callers) {
            if (caller.getSimpleName().endsWith("Request")
                    && !caller.isRecord()
                    && caller.getModifiers().contains(JavaModifier.PUBLIC)) {
                reqQueue.add(caller);
            }
        }
        while (!reqQueue.isEmpty()) {
            var req = reqQueue.removeFirst();
            for (var field : req.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                for (var raw : field.getType().getAllInvolvedRawTypes()) {
                    var component = raw.getBaseComponentType();
                    if (component.getPackageName().startsWith(BASE)
                            && callerRequestFieldTypes.add(component.getName())) {
                        reqQueue.add(component);
                    }
                }
            }
        }

        // Find root downstream *Request types constructed by this caller.
        var roots = new ArrayDeque<JavaClass>();
        for (var type : allClasses) {
            if (isTargetRootRequest.test(type)
                    && (constructedByBuilder.contains(type.getName()) || constructedByCtor.contains(type.getName()))) {
                roots.add(type);
            }
        }

        var violations = new TreeSet<String>();
        var visited = new HashSet<String>();
        while (!roots.isEmpty()) {
            var dto = roots.removeFirst();
            if (!visited.add(dto.getName())) {
                continue;
            }
            if (dto.isInterface() || dto.isEnum() || dto.getModifiers().contains(JavaModifier.ABSTRACT)) {
                continue;
            }
            // If this DTO is constructed via canonical constructor, or forwarded via toBuilder() (either from the
            // caller's own *Request input or without ever being built from scratch via builder()), all its fields are
            // accounted for (still enqueue nested DTOs that are themselves constructed via builder).
            boolean allFieldsSetByCtorOrForward = constructedByCtor.contains(dto.getName())
                    || (forwardedViaToBuilder.contains(dto.getName())
                            && (callerRequestFieldTypes.contains(dto.getName())
                                    || !constructedByBuilder.contains(dto.getName())));
            var setters = fieldsSetByBuilder.getOrDefault(dto.getName(), Set.of());
            var withers = witherFieldsCalled.getOrDefault(dto.getName(), Set.of());

            for (var field : dto.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                var fieldKey = dto.getName() + "." + field.getName();
                boolean wired = allFieldsSetByCtorOrForward
                        || setters.contains(field.getName())
                        || withers.contains(field.getName());
                if (!wired && !scopedUnwired.contains(fieldKey)) {
                    violations.add(callerLabel + " -> " + fieldKey);
                }
                // Only descend into nested DTOs that this caller actually constructs via builder or constructor.
                if (wired) {
                    for (var raw : field.getType().getAllInvolvedRawTypes()) {
                        var candidate = raw.getBaseComponentType();
                        if (isNestedRequestDto(candidate, dto.getPackageName())
                                && (constructedByBuilder.contains(candidate.getName())
                                        || constructedByCtor.contains(candidate.getName()))) {
                            roots.add(candidate);
                        }
                    }
                }
            }
        }
        return violations;
    }

    private static boolean isCalculatorRequestType(JavaClass c) {
        if (!RuleScopes.isInCalculatorArea(c)) {
            return false;
        }
        var simple = c.getSimpleName();
        return simple.endsWith("Request") && !c.isInterface() && !c.isEnum();
    }

    private static boolean isNestedRequestDto(JavaClass candidate, String requestPackage) {
        if (candidate.isInterface()
                || candidate.isEnum()
                || candidate.getSimpleName().endsWith("Builder")) {
            return false;
        }
        return RuleScopes.isInPackage(candidate.getPackageName(), requestPackage);
    }

    private static String topLevelName(JavaClass c) {
        var name = c.getName();
        int dollar = name.indexOf('$');
        return dollar >= 0 ? name.substring(0, dollar) : name;
    }
}
