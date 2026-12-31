package com.jagsits.financial.app;

import static java.util.Comparator.comparing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.util.ClassUtils;
import org.springframework.util.function.SingletonSupplier;

/**
 * Concrete subtypes reachable from a polymorphic base within the same code source, indexed from a single classpath
 * metadata scan per JVM and cached per base class.
 */
public final class PolymorphicSubtypes {

    private static final String CLASSES = "classpath*:com/jagsits/financial/**/*.class";
    private static final SingletonSupplier<Index> INDEX = SingletonSupplier.of(PolymorphicSubtypes::scan);
    private static final Map<Class<?>, List<Class<?>>> KINDS_CACHE = new ConcurrentHashMap<>();

    private PolymorphicSubtypes() {}

    /** Concrete independent subtypes of {@code base} in {@code base}'s code source, sorted by class name. */
    public static List<Class<?>> of(Class<?> base) {
        return KINDS_CACHE.computeIfAbsent(base, key -> INDEX.obtain().kinds(key));
    }

    private static Index scan() {
        var resolver = new PathMatchingResourcePatternResolver();
        var readerFactory = new SimpleMetadataReaderFactory(resolver);
        var direct = new HashMap<String, List<String>>();
        var concrete = new HashSet<String>();
        try {
            for (var resource : resolver.getResources(CLASSES)) {
                var metadata = readerFactory.getMetadataReader(resource).getClassMetadata();
                var name = metadata.getClassName();
                if (metadata.isConcrete() && metadata.isIndependent()) {
                    concrete.add(name);
                }
                var superName = metadata.getSuperClassName();
                if (superName != null) {
                    direct.computeIfAbsent(superName, _ -> new ArrayList<>()).add(name);
                }
                for (var iface : metadata.getInterfaceNames()) {
                    direct.computeIfAbsent(iface, _ -> new ArrayList<>()).add(name);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot scan classpath for polymorphic kinds", e);
        }
        return new Index(direct, concrete);
    }

    @RequiredArgsConstructor
    private static final class Index {

        private final Map<String, List<String>> direct;
        private final Set<String> concrete;

        List<Class<?>> kinds(Class<?> base) {
            var source = codeSource(base);
            var loader = base.getClassLoader();
            var queue = new ArrayDeque<String>();
            var visited = new HashSet<String>();
            var found = new ArrayList<Class<?>>();
            queue.add(base.getName());
            visited.add(base.getName());
            while (!queue.isEmpty()) {
                for (var child : direct.getOrDefault(queue.poll(), List.of())) {
                    if (visited.add(child)) {
                        queue.add(child);
                        if (concrete.contains(child)) {
                            var kind = ClassUtils.resolveClassName(child, loader);
                            if (codeSource(kind).equals(source)) {
                                found.add(kind);
                            }
                        }
                    }
                }
            }
            found.sort(comparing(Class::getName));
            return List.copyOf(found);
        }
    }

    private static String codeSource(Class<?> type) {
        var source = type.getProtectionDomain().getCodeSource();
        return source == null ? "" : String.valueOf(source.getLocation());
    }
}
