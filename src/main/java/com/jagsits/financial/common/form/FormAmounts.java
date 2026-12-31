package com.jagsits.financial.common.form;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The amounts a result or a request puts on forms: each {@link FormLine} on a record's components and methods or a
 * class's fields (a built request's), and those of the records it holds, directly or in a list or a map's values
 * (scoped by {@link OnForm}); a request's classes also those of the classes of the application they hold. A result's
 * records hold request classes only as what they carry to another year (next year's year before last), not as lines
 * of their own, so a record's classes are left out, as are empty components.
 */
public final class FormAmounts {

    private static final String APPLICATION = "com.jagsits.financial.";

    /**
     * Each class's members as {@link #add} reads them, worked out from its reflection once: the validating calculators
     * of the tests read every request and response, and reading a class's components, methods, fields and annotations
     * again for each was most of that.
     */
    private static final ClassValue<Members> MEMBERS_CACHE = new ClassValue<>() {
        @Override
        protected Members computeValue(Class<?> type) {
            return membersOf(type, false);
        }
    };

    /**
     * Same as {@link #MEMBERS_CACHE}, keeping only members that can transitively hold a non-cent ({@link
     * Precision#DOLLARS}) {@link FormLine}: {@link Money} is always at whole cents, so {@link Precision#CENTS} lines
     * can never be off precision.
     */
    private static final ClassValue<Members> OFF_PRECISION_MEMBERS_CACHE = new ClassValue<>() {
        @Override
        protected Members computeValue(Class<?> type) {
            return membersOf(type, true);
        }
    };

    private FormAmounts() {}

    public static List<FormAmount> of(Object result) {
        var amounts = new ArrayList<FormAmount>();
        add(result, null, amounts);
        return amounts;
    }

    /**
     * Amounts on form lines whose value is off their line's precision: allocates nothing when every amount conforms
     * (the common case in the validating test proxies).
     */
    public static List<FormAmount> offPrecision(Object result) {
        var off = new ArrayList<FormAmount>(0);
        addOffPrecision(result, null, off);
        return off.isEmpty() ? List.of() : off;
    }

    private static void add(Object holder, @Nullable Form scope, List<FormAmount> amounts) {
        var members = MEMBERS_CACHE.get(holder.getClass());
        var list = members.members();
        boolean classes = members.classes();
        for (int i = 0; i < list.size(); i++) {
            var member = list.get(i);
            addMember(member, member.read(holder), scope, classes, amounts);
        }
    }

    private static void addOffPrecision(Object holder, @Nullable Form scope, List<FormAmount> off) {
        var members = OFF_PRECISION_MEMBERS_CACHE.get(holder.getClass());
        var list = members.members();
        if (list.isEmpty()) {
            return;
        }
        boolean classes = members.classes();
        for (int i = 0; i < list.size(); i++) {
            var member = list.get(i);
            addOffPrecisionMember(member, member.read(holder), scope, classes, off);
        }
    }

    /**
     * A record's components in their order, then its other annotated methods by name (netIncome, total); an
     * application class's fields, its superclasses' too (a built request's); nothing of any other class.
     */
    private static Members membersOf(Class<?> type, boolean nonCentOnly) {
        var visiting = new HashSet<Class<?>>();
        if (Record.class.isAssignableFrom(type)) {
            var components = Arrays.stream(type.getRecordComponents())
                    .map(RecordComponent::getAccessor)
                    .toList();
            Set<String> names = components.stream().map(Method::getName).collect(toSet());
            var others = Arrays.stream(type.getMethods())
                    .filter(m -> m.getParameterCount() == 0
                            && !names.contains(m.getName())
                            && hasMatchingFormLine(m, nonCentOnly))
                    .sorted(comparing(Method::getName));
            return Members.builder()
                    .classes(false)
                    .members(Stream.concat(components.stream(), others)
                            .filter(m -> mayHoldAmounts(
                                    m.getGenericReturnType(), m.getReturnType(), m, false, nonCentOnly, visiting))
                            .map(m -> member(m, nonCentOnly))
                            .toList())
                    .build();
        }
        var fields = new ArrayList<Member>();
        if (type.getName().startsWith(APPLICATION)) {
            for (Class<?> each = type; each != Object.class; each = each.getSuperclass()) {
                for (var field : each.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())
                            && !Modifier.isTransient(field.getModifiers())
                            && mayHoldAmounts(
                                    field.getGenericType(), field.getType(), field, true, nonCentOnly, visiting)) {
                        fields.add(member(field, nonCentOnly));
                    }
                }
            }
        }
        return Members.builder().classes(true).members(fields).build();
    }

    private static boolean hasMatchingFormLine(AnnotatedElement element, boolean nonCentOnly) {
        var lines = element.getAnnotationsByType(FormLine.class);
        if (!nonCentOnly) {
            return lines.length > 0;
        }
        for (var line : lines) {
            if (line.precision() != Precision.CENTS) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a member declared of {@code type} can hold anything {@link #addMember} reads: not a primitive or an enum,
     * not an amount on no line, not a collection/map whose declared element/value type can hold no amounts, and not a
     * final class or record whose transitive members hold no amounts. The rest (an interface, a non-final class, a
     * wildcard) is read and told by its value.
     */
    private static boolean mayHoldAmounts(
            Type genericType,
            Class<?> type,
            AnnotatedElement member,
            boolean classes,
            boolean nonCentOnly,
            Set<Class<?>> visiting) {
        if (type.isPrimitive() || type.isArray() || Enum.class.isAssignableFrom(type)) {
            return false;
        }
        if (Money.class.isAssignableFrom(type)) {
            return hasMatchingFormLine(member, nonCentOnly);
        }
        if (Collection.class.isAssignableFrom(type)) {
            if (genericType instanceof ParameterizedType pt && pt.getActualTypeArguments().length == 1) {
                return typeMayHoldAmounts(pt.getActualTypeArguments()[0], member, classes, nonCentOnly, visiting);
            }
            return true;
        }
        if (Map.class.isAssignableFrom(type)) {
            if (genericType instanceof ParameterizedType pt && pt.getActualTypeArguments().length == 2) {
                return typeMayHoldAmounts(pt.getActualTypeArguments()[1], member, classes, nonCentOnly, visiting);
            }
            return true;
        }
        return classMayHoldAmounts(type, classes, nonCentOnly, visiting);
    }

    private static boolean typeMayHoldAmounts(
            Type type, AnnotatedElement member, boolean classes, boolean nonCentOnly, Set<Class<?>> visiting) {
        if (type instanceof Class<?> cls) {
            if (Money.class.isAssignableFrom(cls)) {
                return hasMatchingFormLine(member, nonCentOnly);
            }
            return classMayHoldAmounts(cls, classes, nonCentOnly, visiting);
        }
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> raw) {
            if (Collection.class.isAssignableFrom(raw) && pt.getActualTypeArguments().length == 1) {
                return typeMayHoldAmounts(pt.getActualTypeArguments()[0], member, classes, nonCentOnly, visiting);
            }
            if (Map.class.isAssignableFrom(raw) && pt.getActualTypeArguments().length == 2) {
                return typeMayHoldAmounts(pt.getActualTypeArguments()[1], member, classes, nonCentOnly, visiting);
            }
            return classMayHoldAmounts(raw, classes, nonCentOnly, visiting);
        }
        return true;
    }

    private static boolean classMayHoldAmounts(
            Class<?> type, boolean classes, boolean nonCentOnly, Set<Class<?>> visiting) {
        if (type.isPrimitive()
                || type.isArray()
                || Enum.class.isAssignableFrom(type)
                || Money.class.isAssignableFrom(type)) {
            return false;
        }
        if (!Modifier.isFinal(type.getModifiers())
                || Collection.class.isAssignableFrom(type)
                || Map.class.isAssignableFrom(type)) {
            return true;
        }
        if (Record.class.isAssignableFrom(type)) {
            if (!visiting.add(type)) {
                return false;
            }
            try {
                var components = type.getRecordComponents();
                for (var component : components) {
                    var accessor = component.getAccessor();
                    if (mayHoldAmounts(
                            accessor.getGenericReturnType(),
                            accessor.getReturnType(),
                            accessor,
                            false,
                            nonCentOnly,
                            visiting)) {
                        return true;
                    }
                }
                for (var method : type.getMethods()) {
                    if (method.getParameterCount() == 0 && hasMatchingFormLine(method, nonCentOnly)) {
                        if (mayHoldAmounts(
                                method.getGenericReturnType(),
                                method.getReturnType(),
                                method,
                                false,
                                nonCentOnly,
                                visiting)) {
                            return true;
                        }
                    }
                }
                return false;
            } finally {
                visiting.remove(type);
            }
        }
        if (classes && type.getName().startsWith(APPLICATION)) {
            if (!visiting.add(type)) {
                return false;
            }
            try {
                for (Class<?> each = type; each != Object.class; each = each.getSuperclass()) {
                    for (var field : each.getDeclaredFields()) {
                        if (!Modifier.isStatic(field.getModifiers())
                                && !Modifier.isTransient(field.getModifiers())
                                && mayHoldAmounts(
                                        field.getGenericType(), field.getType(), field, true, nonCentOnly, visiting)) {
                            return true;
                        }
                    }
                }
                return false;
            } finally {
                visiting.remove(type);
            }
        }
        return false;
    }

    private static <T extends AccessibleObject & AnnotatedElement> Member member(T element, boolean nonCentOnly) {
        // A calculator's package-private record (CppYear) is read too.
        element.trySetAccessible();
        var onForm = element.getAnnotation(OnForm.class);
        try {
            var reader = switch (element) {
                case Method method -> MethodHandles.lookup().unreflect(method);
                case Field field -> MethodHandles.lookup().unreflectGetter(field);
                default -> throw new IllegalStateException("Not a member: " + element);
            };
            return Member.builder()
                    .name(element.toString())
                    .reader(reader.asType(MethodType.methodType(Object.class, Object.class)))
                    .lines(Arrays.stream(element.getAnnotationsByType(FormLine.class))
                            .filter(line -> !nonCentOnly || line.precision() != Precision.CENTS)
                            .map(line -> Line.builder()
                                    .form(line.form())
                                    .line(line.line())
                                    .precision(line.precision())
                                    .build())
                            .toList())
                    .onForm(onForm == null ? null : onForm.value())
                    .build();
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Can't read " + element, e);
        }
    }

    private static void addMember(
            Member member, @Nullable Object value, @Nullable Form scope, boolean classes, List<FormAmount> amounts) {
        var nestedScope = member.onForm() == null ? scope : member.onForm();
        addItem(member, value, scope, nestedScope, classes, amounts);
    }

    private static void addItem(
            Member member,
            @Nullable Object value,
            @Nullable Form scope,
            @Nullable Form nestedScope,
            boolean classes,
            List<FormAmount> amounts) {
        switch (value) {
            case Money money -> addMoney(member, money, scope, amounts);
            case Record nested -> add(nested, nestedScope, amounts);
            case Collection<?> items -> {
                if (!items.isEmpty()) {
                    addEach(member, items, scope, nestedScope, classes, amounts);
                }
            }
            case Map<?, ?> map -> {
                if (!map.isEmpty()) {
                    addEach(member, map.values(), scope, nestedScope, classes, amounts);
                }
            }
            case Enum<?> ignored -> {}
            case null -> {}
            default -> {
                if (classes) {
                    add(value, nestedScope, amounts);
                }
            }
        }
    }

    private static void addMoney(Member member, Money money, @Nullable Form scope, List<FormAmount> amounts) {
        for (var line : member.lines()) {
            if (scope == null || line.form() == scope) {
                amounts.add(FormAmount.builder()
                        .form(line.form())
                        .line(line.line())
                        .precision(line.precision())
                        .amount(money)
                        .build());
            }
        }
    }

    private static void addOffPrecisionMember(
            Member member, @Nullable Object value, @Nullable Form scope, boolean classes, List<FormAmount> off) {
        if (value == null || value instanceof Enum<?>) {
            return;
        }
        var nestedScope = member.onForm() == null ? scope : member.onForm();
        addOffPrecisionItem(member, value, scope, nestedScope, classes, off);
    }

    private static void addOffPrecisionItem(
            Member member,
            @Nullable Object value,
            @Nullable Form scope,
            @Nullable Form nestedScope,
            boolean classes,
            List<FormAmount> off) {
        if (value == null || value instanceof Enum<?>) {
            return;
        }
        switch (value) {
            case Money money -> addOffPrecisionMoney(member, money, scope, off);
            case Record nested -> addOffPrecision(nested, nestedScope, off);
            case Collection<?> items -> {
                if (!items.isEmpty()) {
                    addOffPrecisionEach(member, items, scope, nestedScope, classes, off);
                }
            }
            case Map<?, ?> map -> {
                if (!map.isEmpty()) {
                    addOffPrecisionEach(member, map.values(), scope, nestedScope, classes, off);
                }
            }
            default -> {
                if (classes) {
                    addOffPrecision(value, nestedScope, off);
                }
            }
        }
    }

    private static void addOffPrecisionMoney(Member member, Money money, @Nullable Form scope, List<FormAmount> off) {
        var lines = member.lines();
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if ((scope == null || line.form() == scope) && !line.precision().isAt(money)) {
                off.add(FormAmount.builder()
                        .form(line.form())
                        .line(line.line())
                        .precision(line.precision())
                        .amount(money)
                        .build());
            }
        }
    }

    private static void addOffPrecisionEach(
            Member member,
            Collection<?> items,
            @Nullable Form scope,
            @Nullable Form nestedScope,
            boolean classes,
            List<FormAmount> off) {
        if (items instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                addOffPrecisionItem(member, list.get(i), scope, nestedScope, classes, off);
            }
            return;
        }
        for (var item : items) {
            addOffPrecisionItem(member, item, scope, nestedScope, classes, off);
        }
    }

    private static void addEach(
            Member member,
            Collection<?> items,
            @Nullable Form scope,
            @Nullable Form nestedScope,
            boolean classes,
            List<FormAmount> amounts) {
        for (var item : items) {
            addItem(member, item, scope, nestedScope, classes, amounts);
        }
    }

    /** @param classes whether the classes of the application its members hold are read too (a request's) */
    @Builder(toBuilder = true)
    private record Members(boolean classes, List<Member> members) {

        Members {
            members = List.copyOf(members);
        }
    }

    /** A {@link FormLine} as {@link #addMember} reads it, off its annotation once. */
    @Builder(toBuilder = true)
    private record Line(Form form, String line, Precision precision) {

        Line {
            requireNonNull(form);
            requireNonNull(line);
            requireNonNull(precision);
        }
    }

    /**
     * A record's component or annotated method, or a class's field, with what {@link #addMember} reads of it.
     *
     * @param name the member, for an error's message
     * @param reader its value of a holder, as a method handle from any holder to any value: the validating calculators
     *     read every member of every request and response, and reflection's own call was a third of that
     * @param onForm the form its value's lines are on, where it says ({@link OnForm})
     */
    @Builder(toBuilder = true)
    private record Member(
            String name,
            MethodHandle reader,
            List<Line> lines,
            @Nullable Form onForm) {

        Member {
            requireNonNull(name);
            requireNonNull(reader);
            lines = List.copyOf(lines);
        }

        @Nullable
        Object read(Object holder) {
            try {
                return (Object) reader.invokeExact(holder);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException("Can't read " + name, e);
            }
        }
    }
}
