package com.jagsits.financial.app;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.ImportedClasses;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.NamedBy;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.tngtech.archunit.core.domain.JavaClass;
import java.io.IOException;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.annotation.JsonPOJOBuilder;

/**
 * Every amount a calculator or the projection returns says what it is: a form line or slip box ({@link FormLine}),
 * an official figure with its statute ({@link Statute}), or the planner's own ({@link Planner}). Walks what each
 * endpoint returns: its records' components and its other classes' fields (in the response or not) and the getters
 * written to it, into nested types, lists and maps, and an interface's implementations (a province's own result). A
 * request a response hands back (a calculator's, from a plan) is input, not a result: the walk stops there. A record
 * held by a field that cites a statute (a notional account) is that statute's: its amounts need none of their own.
 */
@Tag("rules")
class ResultSourcesTest implements WithAssertions {

    private static final String BASE = "com.jagsits.financial";
    private static final Set<Class<?>> AMOUNTS = Set.of(Money.class, Rate.class, Factor.class);
    private static final Pattern PLANNER_FIELD_WITH_FORM_LINE_DOC = Pattern.compile(
            "/\\*\\*(?:(?!\\*/).)*(?:\\bline\\s+\\d{3,5}\\b|\\bSchedule\\s+\\d+\\b)(?:(?!\\*/).)*\\*/\\s*"
                    + "(?:@[\\w.]+(?:\\([^)]*\\))?\\s*)*@Planner\\b",
            Pattern.DOTALL);
    private static final Pattern CONTRASTING_FORM_LINE =
            Pattern.compile("without\\s+(?:the\\s+)?[^.;]*\\bline\\s+\\d{3,5}\\b", Pattern.CASE_INSENSITIVE);

    @Test
    void everyAmountSaysWhatItIs() {
        var unclassified = new ArrayList<String>();
        var seen = new HashSet<Object>();
        responses().forEach(response -> walk(response, response.getSimpleName(), false, seen, unclassified));
        assertThat(seen).as("the endpoints' responses").contains(ProjectionEngine.ProjectionResponse.class);
        assertThat(unclassified)
                .as("amounts without @FormLine, @Statute or @Planner")
                .isEmpty();
    }

    /**
     * A record carrying sibling {@link Form} and {@code line} components must use {@link NamedBy} (not
     * {@link Planner}) for its form-line amounts (computed deltas like {@code difference} excepted), and no
     * {@code @Planner} response field may carry a Javadoc citing a CRA form line or schedule.
     */
    @Test
    void plannerDoesNotHideFormLines() throws IOException {
        var violations = new ArrayList<String>();
        var seen = new HashSet<Object>();
        var dummy = new ArrayList<String>();
        responses().forEach(response -> walk(response, response.getSimpleName(), false, seen, dummy));
        var responseTypes = new LinkedHashSet<Class<?>>();
        for (var entry : seen) {
            if (entry instanceof Class<?> c) {
                responseTypes.add(c);
            } else if (entry instanceof List<?> list && !list.isEmpty() && list.getFirst() instanceof Class<?> c) {
                responseTypes.add(c);
            }
        }
        var checkedSources = new HashSet<Path>();
        for (var type : responseTypes) {
            if (type.isRecord()) {
                var components = type.getRecordComponents();
                boolean hasForm = Arrays.stream(components).anyMatch(c -> c.getType() == Form.class);
                boolean hasLine = Arrays.stream(components)
                        .anyMatch(c -> c.getName().equals("line") && c.getType() == String.class);
                if (hasForm && hasLine) {
                    for (var c : components) {
                        if (holdsAmount(c.getGenericType())
                                && !c.getName().equals("difference")
                                && (c.isAnnotationPresent(Planner.class)
                                        || c.getAccessor().isAnnotationPresent(Planner.class))) {
                            violations.add(type.getName() + "." + c.getName()
                                    + " uses @Planner despite sibling Form + line components (use @NamedBy)");
                        }
                    }
                }
            }
            var topLevel = type;
            while (topLevel.getEnclosingClass() != null) {
                topLevel = topLevel.getEnclosingClass();
            }
            var source = Path.of("src/main/java", topLevel.getName().replace('.', '/') + ".java");
            if (checkedSources.add(source) && Files.exists(source)) {
                var text = Files.readString(source);
                var matcher = PLANNER_FIELD_WITH_FORM_LINE_DOC.matcher(text);
                while (matcher.find()) {
                    var snippet = matcher.group();
                    // Allow Javadocs explicitly contrasting a planner figure against a form line ("without ... line
                    // 42100")
                    if (!CONTRASTING_FORM_LINE.matcher(snippet).find()) {
                        violations.add(
                                source + " has @Planner on a field whose Javadoc cites a CRA form line or Schedule");
                    }
                }
            }
        }
        assertThat(violations)
                .as("@Planner hiding form lines on response types")
                .isEmpty();
    }

    private static List<Class<?>> responses() {
        return ImportedClasses.main().stream()
                .filter(c -> c.isAnnotatedWith(RestController.class))
                .flatMap(c -> Arrays.stream(c.reflect().getDeclaredMethods()))
                .filter(m -> AnnotatedElementUtils.hasAnnotation(m, RequestMapping.class))
                .flatMap(m -> types(m.getGenericReturnType()))
                .distinct()
                .toList();
    }

    /** {@code held}: a field holding the type cites a statute, which its amounts take (a notional account's). */
    private static void walk(Class<?> type, String path, boolean held, Set<Object> seen, List<String> unclassified) {
        if (!type.getName().startsWith(BASE + ".")
                || type.isEnum()
                || AMOUNTS.contains(type)
                || isRequest(type)
                || !seen.add(held ? List.of(type, "held") : type)) {
            return;
        }
        if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
            ImportedClasses.main().get(type).getAllSubclasses().stream()
                    .map(JavaClass::reflect)
                    .forEach(t -> walk(t, path + "<" + t.getSimpleName() + ">", held, seen, unclassified));
            if (type.isInterface()) {
                return;
            }
        }
        Set<String> names = new HashSet<>();
        if (type.isRecord()) {
            Arrays.stream(type.getRecordComponents()).forEach(c -> {
                names.add(c.getName());
                check(c, c.getAccessor(), c.getGenericType(), path + "." + c.getName(), held, seen, unclassified);
            });
        } else {
            Arrays.stream(type.getDeclaredFields())
                    .filter(f -> !Modifier.isStatic(f.getModifiers()) && !f.isSynthetic())
                    .forEach(f -> {
                        names.add(f.getName());
                        check(
                                f,
                                getter(type, f),
                                f.getGenericType(),
                                path + "." + f.getName(),
                                held,
                                seen,
                                unclassified);
                    });
        }
        Arrays.stream(type.getDeclaredMethods())
                .filter(m -> m.getParameterCount() == 0
                        && !names.contains(m.getName())
                        && (m.isAnnotationPresent(JsonProperty.class)
                                || m.getAnnotationsByType(FormLine.class).length > 0))
                .forEach(m -> check(
                        m, m, m.getGenericReturnType(), path + "." + m.getName() + "()", held, seen, unclassified));
    }

    /** Read from JSON: Lombok's {@code @Jacksonized} builder, or for a polymorphic base, each of its kinds'. */
    private static boolean isRequest(Class<?> type) {
        if (Modifier.isAbstract(type.getModifiers()) && !type.isInterface()) {
            var kinds = ImportedClasses.main().get(type).getAllSubclasses().stream()
                    .map(JavaClass::reflect)
                    .filter(k -> !Modifier.isAbstract(k.getModifiers()))
                    .toList();
            return !kinds.isEmpty() && kinds.stream().allMatch(ResultSourcesTest::isRequest);
        }
        return Arrays.stream(type.getDeclaredClasses()).anyMatch(c -> c.isAnnotationPresent(JsonPOJOBuilder.class));
    }

    /** Its Lombok getter, where its annotations may be instead; the field itself when there's none. */
    private static AnnotatedElement getter(Class<?> type, Field field) {
        var name = (field.getType() == boolean.class ? "is" : "get") + StringUtils.capitalize(field.getName());
        return Arrays.stream(type.getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == 0)
                .<AnnotatedElement>map(m -> m)
                .findFirst()
                .orElse(field);
    }

    private static void check(
            AnnotatedElement element,
            AnnotatedElement accessor,
            Type type,
            String path,
            boolean held,
            Set<Object> seen,
            List<String> unclassified) {
        if (holdsAmount(type) && !held && unclassified(element) && unclassified(accessor)) {
            unclassified.add(path);
        }
        namedBy(element, accessor).ifPresent(ann -> {
            if (!namesItsSource(accessor, ann.value(), String.class)) {
                unclassified.add(path + " (no string " + ann.value() + " beside it)");
            }
            if (!ann.form().isEmpty() && !namesItsSource(accessor, ann.form(), Form.class)) {
                unclassified.add(path + " (no Form " + ann.form() + " beside it)");
            }
        });
        // Only a record takes its holder's statute, as the amounts' paths give it (DefaultAmountPaths).
        var cites = held || (type instanceof Class<?> c && c.isRecord() && (cites(element) || cites(accessor)));
        types(type).forEach(t -> walk(t, path, cites, seen, unclassified));
    }

    private static boolean cites(AnnotatedElement element) {
        return element.getAnnotationsByType(Statute.class).length > 0;
    }

    private static Optional<NamedBy> namedBy(AnnotatedElement element, AnnotatedElement accessor) {
        return Stream.of(element, accessor)
                .map(e -> e.getAnnotation(NamedBy.class))
                .filter(Objects::nonNull)
                .findFirst();
    }

    /** Whether the type the amount is in has a component (or field) {@code name} of {@code expectedType}. */
    private static boolean namesItsSource(AnnotatedElement accessor, String name, Class<?> expectedType) {
        if (!(accessor instanceof Member member)) {
            return false;
        }
        var type = member.getDeclaringClass();
        return type.isRecord()
                ? Arrays.stream(type.getRecordComponents())
                        .anyMatch(c -> c.getName().equals(name) && c.getType() == expectedType)
                : Arrays.stream(type.getDeclaredFields())
                        .anyMatch(f -> f.getName().equals(name) && f.getType() == expectedType);
    }

    private static boolean unclassified(AnnotatedElement element) {
        return element.getAnnotationsByType(FormLine.class).length == 0
                && !element.isAnnotationPresent(NamedBy.class)
                && element.getAnnotationsByType(Statute.class).length == 0
                && !element.isAnnotationPresent(StatuteByJurisdiction.class)
                && !element.isAnnotationPresent(FormLineByJurisdiction.class)
                && !element.isAnnotationPresent(Planner.class);
    }

    private static boolean holdsAmount(Type type) {
        return types(type).anyMatch(AMOUNTS::contains);
    }

    private static Stream<Class<?>> types(Type type) {
        if (type instanceof Class<?> c) {
            return Stream.of(c);
        }
        if (type instanceof ParameterizedType p) {
            return Stream.concat(
                    types(p.getRawType()),
                    Arrays.stream(p.getActualTypeArguments()).flatMap(ResultSourcesTest::types));
        }
        return Stream.empty();
    }
}
