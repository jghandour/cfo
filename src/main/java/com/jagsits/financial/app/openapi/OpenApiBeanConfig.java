package com.jagsits.financial.app.openapi;

import com.jagsits.financial.app.PolymorphicSubtypes;
import com.jagsits.financial.app.guide.Guide;
import io.swagger.v3.core.jackson.ModelResolver;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

/**
 * The API's OpenAPI spec (docs/api.md, The OpenAPI spec), served by springdoc at /v3/api-docs: with the web server
 * only, as springdoc's own beans are.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true", matchIfMissing = true)
public class OpenApiBeanConfig {

    /**
     * One per JVM, as swagger's model converters are: springdoc replaces the resolver in them with each new context's,
     * so a context made earlier (a test's, cached) would otherwise read names only a later one's resolver recorded.
     * The names are the types' alone, so every context can share them.
     */
    private static final SchemaNames SCHEMA_NAMES = new DefaultSchemaNames();

    @Bean
    SchemaNames schemaNames() {
        return SCHEMA_NAMES;
    }

    /**
     * Springdoc registers its model converters (including our {@link SchemaModelResolver}) and extra schemas through
     * these two side-effecting beans that {@link OpenApiWebMvcResource} does not depend on directly.
     */
    @Bean
    @DependsOn({"modelConverterRegistrar", "initExtraSchemas"})
    OpenApiSpec openApiSpec(OpenApiWebMvcResource resource, ObjectMapperProvider mappers) {
        return new DefaultOpenApiSpec(resource, mappers);
    }

    /** Swagger's resolver with the spec's names for the schemas. */
    @Bean
    ModelResolver schemaNamingModelResolver(ObjectMapperProvider mapperProvider, SchemaNames names) {
        return new SchemaModelResolver(mapperProvider.jsonMapper(), names);
    }

    @Bean
    OpenApiCustomizer specHeader(@Value("${financial.api-conventions}") String conventions) {
        return new SpecHeader(conventions);
    }

    @Bean
    OpenApiCustomizer operationIds() {
        return new OperationIds();
    }

    @Bean
    OperationCustomizer areaTag() {
        return (operation, handler) -> operation.tags(List.of(AreaTags.area(handler.getBeanType())));
    }

    @Bean
    OpenApiCustomizer areaTags() {
        return new AreaTags();
    }

    @Bean
    OpenApiCustomizer errorResponses() {
        return new ErrorResponses();
    }

    /** The kinds first, so each is a schema of its own with its fields when its rules are applied. */
    @Bean
    OpenApiCustomizer schemaRules(SchemaNames names, Guide guide) {
        var polymorphic = new PolymorphicSchemas(names, PolymorphicSubtypes::of);
        var fields = new FieldSchemas(names, guide);
        return api -> {
            polymorphic.customise(api);
            fields.customise(api);
        };
    }
}
