package com.jagsits.financial.app.openapi;

import static java.util.stream.Collectors.toSet;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.util.AnnotationsUtils;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.annotation.Annotation;
import java.math.BigDecimal;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.introspect.BeanPropertyDefinition;

/**
 * Swagger's own resolver, except that a field's {@code @JsonIgnoreProperties} makes a schema of its own. Swagger leaves
 * the properties out of the type's schema, which every other use of the type shares by its name: the projection's
 * {@code CorporateYear.tax} leaves out a {@code CorporateTax}'s {@code name}, {@code warnings} and {@code nextOpening},
 * and the corporate tax calculator's answer lost them too, by whichever was resolved last.
 */
final class SchemaModelResolver extends ModelResolver {

    private final SchemaNames names;

    SchemaModelResolver(ObjectMapper mapper, SchemaNames names) {
        super(mapper, names.resolver());
        this.names = names;
    }

    @Override
    // ModelConverter's own signature returns a raw Schema, and none for a type it leaves to the next converter.
    @SuppressWarnings("rawtypes")
    public @Nullable Schema resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        var ignored = ignoredProperties(type);
        if (!ignored.isEmpty() && type.getName() == null) {
            var javaType = _mapper.constructType(type.getType());
            type.setName(_typeName(javaType) + "_without_" + String.join("_", ignored));
            names.alias(type.getName(), javaType);
        }
        var value = valueType(type);
        if (value != null) {
            return value;
        }
        var schema = super.resolve(type, context, chain);
        if (schema != null) {
            markAccess(schema, _mapper.constructType(type.getType()), ignored, context);
        }
        return schema;
    }

    /**
     * Swagger lists what Jackson writes. A type it builds with a builder ({@code @Jacksonized}) reads more: a property
     * only the builder reads is added, {@code writeOnly}, and one only Jackson writes (a computed value) is marked
     * {@code readOnly}: OpenAPI 3.1's form for a schema that is a request and a response. Both lists are Jackson's
     * own introspection, the serialization's and the builder's.
     */
    private void markAccess(Schema<?> schema, JavaType type, Set<String> ignored, ModelConverterContext context) {
        var ref = schema.get$ref();
        Schema<?> model =
                ref == null ? schema : context.getDefinedModels().get(ref.substring(ref.lastIndexOf('/') + 1));
        var builder = builderProperties(type);
        if (model == null || builder.isEmpty()) {
            return;
        }
        var written = names(_mapper._serializationContext().introspectBeanDescription(type));
        if (model.getProperties() != null) {
            model.getProperties().forEach((name, property) -> {
                if (!builder.containsKey(name)) {
                    property.setReadOnly(true);
                }
            });
        }
        builder.forEach((name, definition) -> {
            if (!written.contains(name) && !ignored.contains(name)) {
                model.addProperty(name, writeOnly(definition, context));
            }
        });
    }

    private Schema<?> writeOnly(BeanPropertyDefinition definition, ModelConverterContext context) {
        var annotated = new AnnotatedType()
                .type(definition.getPrimaryType())
                .schemaProperty(true)
                .propertyName(definition.getName())
                .skipSchemaName(true)
                .resolveAsRef(true)
                .ctxAnnotations(definition.getPrimaryMember().annotations().toArray(Annotation[]::new));
        var property = AnnotationsUtils.clone(context.resolve(annotated), true);
        if (!definition.getPrimaryType().isContainerType() && isObjectSchema(property) && property.getName() != null) {
            property = new JsonSchema().$ref("#/components/schemas/" + property.getName());
        }
        property.setWriteOnly(true);
        return property;
    }

    /**
     * The properties the type's builder reads that are fields of the type, by name; none for a type with no builder.
     * The builder has more: its own helper methods.
     */
    private Map<String, BeanPropertyDefinition> builderProperties(JavaType type) {
        var context = _mapper._deserializationContext();
        var value = context.introspectBeanDescription(type);
        var builder = context.getAnnotationIntrospector().findPOJOBuilder(context.getConfig(), value.getClassInfo());
        if (builder == null) {
            return Map.of();
        }
        var properties = new TreeMap<String, BeanPropertyDefinition>();
        context.introspectBeanDescriptionForBuilder(_mapper.constructType(builder), value).findProperties().stream()
                .filter(property -> FieldSchemas.field(type.getRawClass(), property.getName())
                        .isPresent())
                .forEach(property -> properties.put(property.getName(), property));
        return properties;
    }

    private static Set<String> names(BeanDescription description) {
        return description.findProperties().stream()
                .map(BeanPropertyDefinition::getName)
                .collect(toSet());
    }

    /**
     * An amount is in whole cents ({@code Money} refuses a finer one when reading); a rate and a factor have formats
     * of their own, for a client to tell them from any other number. {@code WorkingMoney} is never serialized.
     */
    private static @Nullable Schema<?> number(Class<?> raw) {
        var schema = new JsonSchema();
        if (raw == Money.class) {
            schema.setMultipleOf(new BigDecimal("0.01"));
            schema.setFormat("money");
        } else if (raw == Rate.class) {
            schema.setFormat("rate");
        } else if (raw == Factor.class) {
            schema.setFormat("factor");
        } else {
            return null;
        }
        schema.addType("number");
        schema.setType("number");
        return schema;
    }

    /**
     * The java.time types swagger writes as a string whatever Jackson writes: a {@code Year} is its number, a
     * {@code Month} its number in the year (1 to 12), a {@code YearMonth} {@code yyyy-MM}, and a {@code MonthDay}
     * {@code --MM-dd}. Swagger's own maps of a class to a primitive type don't reach a type Jackson 3 knows as a bean,
     * and {@code LocalDate} it has right (a {@code date}).
     */
    private @Nullable Schema<?> valueType(AnnotatedType type) {
        var raw = _mapper.constructType(type.getType()).getRawClass();
        var number = number(raw);
        if (number != null) {
            return number;
        }
        if (raw == Year.class || raw == BenefitYear.class) {
            var schema = new JsonSchema();
            schema.addType("integer");
            schema.setType("integer");
            return schema;
        }
        if (raw == Month.class) {
            var schema = new JsonSchema();
            schema.addType("integer");
            schema.setType("integer");
            return schema;
        }
        if (raw == YearMonth.class) {
            var schema = new JsonSchema();
            schema.addType("string");
            schema.setType("string");
            schema.setPattern("^\\d{4}-\\d{2}$");
            return schema;
        }
        if (raw == MonthDay.class) {
            var schema = new JsonSchema();
            schema.addType("string");
            schema.setType("string");
            schema.setPattern("^--(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])$");
            return schema;
        }
        return null;
    }

    private static SortedSet<String> ignoredProperties(AnnotatedType type) {
        var ignored = new TreeSet<String>();
        if (type.getCtxAnnotations() != null) {
            Arrays.stream(type.getCtxAnnotations())
                    .filter(JsonIgnoreProperties.class::isInstance)
                    .map(JsonIgnoreProperties.class::cast)
                    .forEach(annotation -> ignored.addAll(Arrays.asList(annotation.value())));
        }
        return ignored;
    }
}
