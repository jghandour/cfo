package com.jagsits.financial;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import java.lang.ref.SoftReference;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;

/**
 * The code's classes as ArchUnit imports them, for the tests that read them outside an {@code @AnalyzeClasses} class:
 * one import of the main classes and one of the tests' a test JVM, each a few hundred MB (every class, member and
 * access an object), held softly so a fork gives it up once no test reads it. A test asks for them where it reads
 * them, never keeping them in a static field: an import each, kept for the fork's life beside its cached contexts, ran
 * a fork out of its heap (docs/performance.md).
 */
public final class ImportedClasses {

    private static final Held<JavaClasses> MAIN = new Held<>(() -> new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(RuleScopes.BASE));

    private static final Held<JavaClasses> TESTS = new Held<>(() -> new ClassFileImporter()
            .withImportOption(new ImportOption.OnlyIncludeTests())
            .importPackages(RuleScopes.BASE));

    private static final Held<List<AnnotatedElement>> MAIN_FIELDS_AND_METHODS = new Held<>(() -> main().stream()
            .map(JavaClass::reflect)
            .flatMap(type -> Stream.<AnnotatedElement>concat(
                    Arrays.stream(type.getDeclaredFields()), Arrays.stream(type.getDeclaredMethods())))
            .toList());

    private ImportedClasses() {}

    /** The main code's classes. */
    public static JavaClasses main() {
        return MAIN.get();
    }

    /** The tests' classes. */
    public static JavaClasses tests() {
        return TESTS.get();
    }

    /** Every field and method the main code's classes declare, as reflection gives them (their annotations read). */
    public static List<AnnotatedElement> mainFieldsAndMethods() {
        return MAIN_FIELDS_AND_METHODS.get();
    }

    /** Turns every {@code static ArchRule} field declared on {@code holder} into a JUnit dynamic test on {@code classes}. */
    static Stream<DynamicTest> ruleTests(Class<?> holder, Supplier<JavaClasses> classes) {
        return Arrays.stream(holder.getDeclaredFields())
                .filter(f -> Modifier.isStatic(f.getModifiers()) && ArchRule.class.isAssignableFrom(f.getType()))
                .map(f -> DynamicTest.dynamicTest(f.getName(), () -> {
                    f.setAccessible(true);
                    ((ArchRule) f.get(null)).check(classes.get());
                }));
    }

    /** A value worked once and held softly: worked again where the collector took it. */
    private static final class Held<T> {

        private final Supplier<T> worked;
        private @Nullable SoftReference<T> held;

        Held(Supplier<T> worked) {
            this.worked = worked;
        }

        synchronized T get() {
            T value = held == null ? null : held.get();
            if (value == null) {
                value = worked.get();
                held = new SoftReference<>(value);
            }
            return value;
        }
    }
}
