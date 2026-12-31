package com.jagsits.financial.app.openapi;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.app.AmountSource;
import com.jagsits.financial.app.AmountSources;
import com.jagsits.financial.app.FieldRules;
import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.id.BudgetItemId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.ClassDividendId;
import com.jagsits.financial.common.id.ContributionId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.common.id.SearchId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.common.id.TrustId;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.time.Year;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;

/**
 * What a class's own fields say of the schema its properties get, which swagger doesn't take the way the API's
 * validation reads them: each property's {@code required} (a field validation holds non-null that nothing fills in
 * first), its bounds ({@code @Positive} is above zero, not from it, and a bound on a {@code Year} or an id counts),
 * and its description, the form line or statute it is (AmountSources), structured too as {@code x-sources}. The rules are
 * {@link FieldRules}; a bound that swagger takes from a list's items ({@code List<@Min(1) Integer>}) is its own and left as it wrote it.
 */
@RequiredArgsConstructor
// swagger's Schema is raw throughout its API
@SuppressWarnings("rawtypes")
final class FieldSchemas implements OpenApiCustomizer {

    /** Each source structured as the sources endpoint gives it (app.AmountSource), its text the description. */
    private static final String SOURCES = "x-sources";

    private final SchemaNames names;
    private final Guide guide;

    @Override
    public void customise(OpenAPI api) {
        Map<String, Schema> schemas = api.getComponents().getSchemas();
        var fields = guide.fields();
        names.types().forEach((name, type) -> describe(name, schemas.get(name), type.getRawClass(), fields));
        names.aliases().forEach((name, type) -> describe(name, schemas.get(name), type.getRawClass(), fields));
    }

    private static void describe(
            String schemaName, @Nullable Schema<?> schema, Class<?> type, Map<String, String> fields) {
        if (schema == null || schema.getProperties() == null) {
            return;
        }
        if (schema.getTypes() == null || schema.getTypes().isEmpty()) {
            schema.addType("object");
        }
        var required = new LinkedHashSet<String>();
        if (schema.getRequired() != null && schema.getRequired().contains("_type")) {
            required.add("_type");
        }
        Map<String, Schema> properties = schema.getProperties();
        properties.forEach((name, property) -> {
            var field = field(type, name);
            var accessor = accessor(type, name);
            if (field.isPresent() && FieldRules.required(annotations(field.get(), accessor), field.get())) {
                required.add(name);
            }
            if (property.get$ref() == null) {
                field.ifPresent(f -> bounds(property, f, accessor));
                field.ifPresent(f -> yearKeys(property, f));
            }
            var sources = AmountSources.of(annotations(field.orElse(null), accessor), null);
            var code = AmountSources.text(sources).orElse(null);
            if (sources.isEmpty() && !name.equals("id")) {
                code = field.flatMap(FieldSchemas::referenced)
                        .map(r -> "The id of " + r)
                        .orElse(null);
            }
            var written = fields.get(schemaName + "." + name);
            if (code != null || written != null) {
                property.setDescription(joined(code, written));
            }
            if (!sources.isEmpty()) {
                property.addExtension(SOURCES, structured(sources));
            }
        });
        schema.setRequired(required.isEmpty() ? null : required.stream().toList());
    }

    /** What the code says, then what the guide adds: "T5 16, Foreign tax paid. The slip's box 16, in dollars." */
    private static String joined(@Nullable String code, @Nullable String written) {
        if (code == null) {
            return requireNonNull(written);
        }
        return written == null ? code : code + ". " + written;
    }

    /** Written as a list of sources, so each says its kind ({@code _type}), as the sources endpoint's do. */
    private static List<?> structured(List<AmountSource> sources) {
        var mapper = Json.mapper();
        var written = mapper.writerFor(mapper.getTypeFactory().constructCollectionType(List.class, AmountSource.class))
                .writeValueAsBytes(sources);
        return mapper.readValue(written, List.class);
    }

    /** A map keyed by {@code Year} has the years' digits for its names, as JSON writes a number as a key. */
    private static void yearKeys(Schema<?> property, Field field) {
        if (field.getGenericType() instanceof ParameterizedType map
                && map.getRawType() == Map.class
                && map.getActualTypeArguments()[0] == Year.class
                && property.getAdditionalProperties() != null) {
            var names = new JsonSchema();
            names.setPattern("^[0-9]{4}$");
            property.setPropertyNames(names);
        }
    }

    /**
     * What an id field names in the request, from its type (a list's or a map's value, for its items): the validators
     * that check the ids are against the request as a whole, so no constraint on the property says it. A type's own
     * {@code id} is what it is called by, not a reference.
     */
    private static Optional<String> referenced(Field field) {
        var type = field.getGenericType();
        if (type instanceof ParameterizedType parameterized) {
            var arguments = parameterized.getActualTypeArguments();
            type = arguments[arguments.length - 1];
        }
        if (type == PersonId.class) {
            return Optional.of("a person in the request");
        }
        if (type == CorporationId.class) {
            return Optional.of("a corporation in the request");
        }
        if (type == AccountId.class) {
            return Optional.of("an account in the request");
        }
        if (type == TrustId.class) {
            return Optional.of("a trust in the request");
        }
        if (type == PropertyId.class) {
            return Optional.of("a property in the request");
        }
        if (type == DebtId.class) {
            return Optional.of("a debt in the request");
        }
        if (type == BusinessId.class) {
            return Optional.of("a business in the request");
        }
        if (type == PolicyId.class) {
            return Optional.of("a life insurance policy in the request");
        }
        if (type == ShareClassId.class) {
            return Optional.of("a share class in the request");
        }
        if (type == IncomeId.class) {
            return Optional.of("an income in the request");
        }
        if (type == ExpenseId.class) {
            return Optional.of("an expense in the request");
        }
        if (type == TransferId.class) {
            return Optional.of("a transfer in the request");
        }
        if (type == ContributionId.class) {
            return Optional.of("a contribution in the request");
        }
        if (type == AdvanceId.class) {
            return Optional.of("a shareholder loan advance in the request");
        }
        if (type == SpousalLoanId.class) {
            return Optional.of("a spousal loan in the request");
        }
        if (type == FundingSourceId.class) {
            return Optional.of("a funding source (account, corporation, or debt) in the request");
        }
        if (type == PartyId.class) {
            return Optional.of("a party (person, corporation, or trust) in the request");
        }
        if (type == RecipientId.class) {
            return Optional.of("a recipient (a person or corporation in the request, or a caller-supplied name)");
        }
        if (type == PayerId.class) {
            return Optional.of("a payer (a corporation, account, or trust in the request, or a caller-supplied name)");
        }
        if (type == InvestmentId.class) {
            return Optional.of("an investment in the request");
        }
        if (type == IncomeTargetId.class) {
            return Optional.of("an income target in the request");
        }
        if (type == BudgetItemId.class) {
            return Optional.of("a budget item in the request");
        }
        if (type == ClassDividendId.class) {
            return Optional.of("a class dividend in the request");
        }
        if (type == SearchId.class) {
            return Optional.of("an optimization search");
        }
        return Optional.empty();
    }

    static Optional<Field> field(Class<?> type, String name) {
        for (var c = type; c != null; c = c.getSuperclass()) {
            try {
                return Optional.of(c.getDeclaredField(name));
            } catch (NoSuchFieldException e) {
                // an inherited field, or a property with no field
            }
        }
        return Optional.empty();
    }

    private static @Nullable Method accessor(Class<?> type, String name) {
        var capitalized = StringUtils.capitalize(name);
        return Arrays.stream(type.getMethods())
                .filter(m -> m.getParameterCount() == 0
                        && (m.getName().equals(name)
                                || m.getName().equals("get" + capitalized)
                                || m.getName().equals("is" + capitalized)))
                .findFirst()
                .orElse(null);
    }

    private static AmountSources.Annotations annotations(@Nullable Field field, @Nullable Method accessor) {
        return new AmountSources.Annotations() {
            @Override
            public <A extends Annotation> @Nullable A get(Class<A> annotation) {
                var onField = field == null ? null : field.getAnnotation(annotation);
                return onField != null || accessor == null ? onField : accessor.getAnnotation(annotation);
            }
        };
    }

    private static void bounds(Schema<?> property, Field field, @Nullable Method accessor) {
        var annotations = annotations(field, accessor);
        property.setMinimum(FieldRules.inclusiveMinimum(annotations));
        property.setMaximum(FieldRules.inclusiveMaximum(annotations));
        property.setExclusiveMinimumValue(FieldRules.exclusiveMinimum(annotations));
        property.setExclusiveMaximumValue(FieldRules.exclusiveMaximum(annotations));
        if (FieldRules.isList(field.getType())) {
            property.setMinItems(FieldRules.leastSize(annotations));
            property.setMaxItems(FieldRules.mostSize(annotations));
        }
        if (FieldRules.isString(field.getType())) {
            property.setMinLength(FieldRules.leastSize(annotations));
            property.setMaxLength(FieldRules.mostSize(annotations));
        }
    }
}
