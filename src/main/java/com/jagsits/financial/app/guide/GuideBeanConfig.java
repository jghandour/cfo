package com.jagsits.financial.app.guide;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;

@Configuration(proxyBeanMethods = false)
public class GuideBeanConfig {

    private static final Path SOURCES = Path.of("src/main/resources/guide");
    private static final Path SCOPE_SOURCES = Path.of("src/main/resources/scope");

    @Bean
    ReferenceFigures referenceFigures(ResourceLoader resourceLoader) {
        var resolver = ResourcePatternUtils.getResourcePatternResolver(resourceLoader);
        return new DefaultReferenceFigures(pattern -> files(resolver, "classpath*:reference/" + pattern));
    }

    @Bean
    Guide guide(ResourceLoader resourceLoader, ReferenceFigures referenceFigures) {
        var resolver = ResourcePatternUtils.getResourcePatternResolver(resourceLoader);
        // Run in the project, the guide is read from its files each request, as the pages and the plans are.
        var location = Files.isDirectory(SOURCES) ? "file:" + SOURCES + "/*/*.md" : "classpath*:guide/*/*.md";
        var scopeLocation =
                Files.isDirectory(SCOPE_SOURCES) ? "file:" + SCOPE_SOURCES + "/*.json" : "classpath*:scope/*.json";
        return new DefaultGuide(
                () -> files(resolver, location), () -> files(resolver, scopeLocation), referenceFigures);
    }

    /** Each file the pattern finds, by its location, with its text. */
    private static Map<String, String> files(ResourcePatternResolver resolver, String pattern) {
        try {
            var files = new LinkedHashMap<String, String>();
            for (var resource : resolver.getResources(pattern)) {
                try (var in = resource.getInputStream()) {
                    files.put(resource.getURL().toString(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
            return files;
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + pattern, e);
        }
    }

    @Bean
    GuideController guideController(Guide guide) {
        return new GuideController(guide);
    }
}
