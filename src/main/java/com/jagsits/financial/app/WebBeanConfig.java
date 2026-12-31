package com.jagsits.financial.app;

import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.hst.SalesTaxNames;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.http.converter.autoconfigure.ServerHttpMessageConvertersCustomizer;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
public class WebBeanConfig {

    private static final String COMMANDS = "api/commands.tsv";
    private static final AmountPaths AMOUNT_PATHS = new DefaultAmountPaths(PolymorphicSubtypes::of);

    @Bean
    JsonMapperBuilderCustomizer projectJsonConfiguration() {
        return Json::configure;
    }

    /**
     * The JSON converter, in its slot after the string converter, in place of Spring Boot's (its customizer's order 0,
     * so this one's set after): the same mapper, reading a request's amounts at their lines' precision.
     */
    @Bean
    @Order(1)
    ServerHttpMessageConvertersCustomizer amountsTakenConverter(JsonMapper mapper) {
        return builder -> builder.withJsonConverter(new AmountsTakenConverter(mapper));
    }

    @Bean
    ApiExceptionHandler apiExceptionHandler() {
        return new ApiExceptionHandler();
    }

    @Bean
    NamesController namesController(SalesTaxNames salesTaxNames) {
        return new NamesController(salesTaxNames);
    }

    /** The classpath scanned once per JVM, shared across Spring contexts and polymorphic types. */
    @Bean
    AmountPaths amountPaths() {
        return AMOUNT_PATHS;
    }

    /** Only with the web server, whose handler methods it reads: a context without one (a calculator's test) has none. */
    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SourcesController sourcesController(
            AmountPaths amountPaths, @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings) {
        return new SourcesController(amountPaths, endpoints(), mappings);
    }

    /** The commands' table (api/commands.tsv, the spec's operations): each id, method, path and summary, a tab between (the first three are read). */
    private static Map<String, SourcesController.Endpoint> endpoints() {
        try (InputStream in = new ClassPathResource(COMMANDS).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .map(line -> line.split("\t"))
                    .collect(toMap(
                            fields -> fields[0],
                            fields -> SourcesController.Endpoint.builder()
                                    .method(RequestMethod.valueOf(fields[1]))
                                    .path(fields[2])
                                    .build()));
        } catch (IOException e) {
            throw new UncheckedIOException("The commands' table " + COMMANDS + " is not readable", e);
        }
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "financial.plans.enabled", matchIfMissing = true)
    LocalPlansController localPlansController(@Value("${financial.plans.folder:plans}") Path folder) {
        return new LocalPlansController(folder);
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "financial.books.enabled", matchIfMissing = true)
    LocalBooksController localBooksController(@Value("${financial.books.folder:books}") Path folder) {
        return new LocalBooksController(folder);
    }
}
