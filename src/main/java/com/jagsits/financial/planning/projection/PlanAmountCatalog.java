package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;
import static org.apache.commons.lang3.StringUtils.isEmpty;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.*;
import lombok.Builder;

/**
 * Found by walking the request's types, so the page keeps no copy.
 *
 * @param fields a field's path as JSON names it, a list's elements by `[]` (`budget.transfers[].amount`) → the
 *               `_type`s it allows
 */
@Builder(toBuilder = true)
record PlanAmountCatalog(List<AmountType> types, Map<String, List<String>> fields) {

    private static final String BASE = "com.jagsits.financial.";

    private static final Map<Class<? extends PlanAmount>, AmountType> TYPES = types(
            type(
                    PlanAmount.Fixed.class,
                    "A fixed amount",
                    "This much each payment, in startDate dollars, grown as chosen"),
            type(
                    PlanAmount.TfsaDollarLimit.class,
                    "TFSA dollar limit",
                    "This year's new TFSA limit only ($7,000 in 2026), spread over the year's payments"),
            type(
                    PlanAmount.TfsaRoom.class,
                    "TFSA room",
                    "All your TFSA contribution room open on the day: the year's limit, unused room carried forward and last year's withdrawals, spread over the year's payments left"),
            type(
                    PlanAmount.FhsaRoom.class,
                    "FHSA room",
                    "All your FHSA participation room open on the day ($8,000 a year plus up to $8,000 carried forward, to the $40,000 lifetime limit), spread over the year's payments left"),
            type(
                    PlanAmount.CesgMaximum.class,
                    "CESG maximum",
                    "The RESP contribution needed to earn the year's full Canada Education Savings Grant ($2,500 per eligible beneficiary, up to $5,000 with catch-up room, within the $50,000 lifetime limit), spread over the year's payments left"),
            type(
                    PlanAmount.ChildBenefits.class,
                    "Child benefits",
                    "The child benefits (CCB, CDB, provincial child benefit) received for the receiving account's child owner and not yet transferred, funded by the child so exempt from attribution (s. 74.1(2))"),
            type(
                    PlanAmount.RrspRoom.class,
                    "RRSP room",
                    "Your RRSP deduction room open on the day (your notice of assessment's limit, this year's new room, less contributions not yet deducted), spread over the year's payments left"),
            type(
                    PlanAmount.RrspNewRoom.class,
                    "RRSP new room",
                    "Only this year's new RRSP room (18% of last year's earned income up to the dollar limit, less your pension adjustment), spread over the year's payments"),
            type(
                    PlanAmount.Ympe.class,
                    "The YMPE",
                    "The year's maximum pensionable earnings (the base CPP's most), spread over the payments"),
            type(
                    PlanAmount.Yampe.class,
                    "The YAMPE",
                    "The year's additional maximum pensionable earnings (the full CPP's most), spread over the payments"),
            type(
                    PlanAmount.MostRrspRoom.class,
                    "The most RRSP room",
                    "Next year's RRSP dollar limit ÷ 18%: the earned income that gives the most room, spread over the payments"),
            type(
                    PlanAmount.OasRecoveryThreshold.class,
                    "OAS recovery threshold",
                    "The year's net income above which the OAS pension is clawed back ($95,323 in 2026)"),
            type(
                    PlanAmount.GisThreshold.class,
                    "GIS threshold",
                    "The year's GIS income cut-off for the household ($23,112 alone, $30,528 with both on OAS, $55,392 with one in 2026)"),
            type(
                    PlanAmount.FederalBracket.class,
                    "Top of a federal bracket",
                    "Where the federal rate rises, for the year: the top of the bracket chosen (the first's $58,523 in 2026)"),
            type(
                    PlanAmount.ProvincialBracket.class,
                    "Top of a provincial bracket",
                    "Where your province's rate rises, for the year: the top of the bracket chosen, in the province you live in that year"),
            type(
                    PlanAmount.Balance.class,
                    "Balance",
                    "All the account can give on the day: a cash account's above its minimum, investments sold whole, a registered plan after withholding"),
            type(
                    PlanAmount.RrifMinimum.class,
                    "RRIF minimum",
                    "What's left of the RRIF's minimum for the year (not withheld on; nothing before it's a RRIF)"),
            type(
                    PlanAmount.LifMinimum.class,
                    "LIF minimum",
                    "What's left of the LIF's minimum for the year (not withheld on)"),
            type(
                    PlanAmount.LifMaximum.class,
                    "LIF maximum",
                    "What's left of the LIF's maximum for the year, withheld on above its minimum (a LIRA pays it once it's a LIF)"),
            type(PlanAmount.UnrealizedGains.class, "All the gain", "Every unrealized gain in the account"),
            type(
                    PlanAmount.CapitalDividendAccount.class,
                    "Capital dividend account",
                    "The corporation's whole CDA as the year starts, spread over the year's payments (a capital dividend)"),
            type(
                    PlanAmount.GeneralRateIncomePool.class,
                    "General rate income pool",
                    "The corporation's whole GRIP as the year starts, spread over the year's payments (an eligible dividend)"),
            type(
                    PlanAmount.Erdtoh.class,
                    "Recover the ERDTOH",
                    "The eligible dividends whose refund brings back all the eligible RDTOH the corporation holds as the year starts (the balance ÷ 38⅓%, within its GRIP)"),
            type(
                    PlanAmount.Nerdtoh.class,
                    "Recover the NERDTOH",
                    "The non-eligible dividends whose refund brings back all the non-eligible RDTOH the corporation holds as the year starts (the balance ÷ 38⅓%)"));

    PlanAmountCatalog {
        types = List.copyOf(types);
        fields = unmodifiableMap(new LinkedHashMap<>(fields));
    }

    static PlanAmountCatalog of() {
        var fields = new TreeMap<String, List<String>>();
        walk(ProjectionRequest.class, "", fields, new HashSet<>());
        return PlanAmountCatalog.builder()
                .types(List.copyOf(TYPES.values()))
                .fields(fields)
                .build();
    }

    @Builder(toBuilder = true)
    record AmountType(@JsonProperty("_type") String type, String label, String help) {

        AmountType {
            requireNonNull(type);
            requireNonNull(label);
            requireNonNull(help);
        }
    }

    private static void walk(Class<?> type, String path, Map<String, List<String>> fields, Set<Class<?>> onPath) {
        if (!type.getName().startsWith(BASE)
                || type.isEnum()
                || PlanAmount.class.isAssignableFrom(type)
                || !onPath.add(type)) {
            return;
        }
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isAnnotationPresent(JsonIgnore.class)) {
                    continue;
                }
                String name = path + jsonName(field);
                var allowed = field.getAnnotation(AllowedAmountTypes.class);
                if (allowed != null) {
                    fields.put(
                            name,
                            Arrays.stream(allowed.value())
                                    .map(PlanAmountCatalog::typeName)
                                    .toList());
                } else {
                    var element = elementOf(field.getGenericType());
                    walk(element.orElse(field.getType()), name + (element.isPresent() ? "[]." : "."), fields, onPath);
                }
            }
        }
        var listed = type.getAnnotation(JsonSubTypes.class);
        if (listed != null) {
            Arrays.stream(listed.value()).forEach(kind -> walk(kind.value(), path, fields, onPath));
        }
        onPath.remove(type);
    }

    private static String jsonName(Field field) {
        var property = field.getAnnotation(JsonProperty.class);
        return property == null || isEmpty(property.value()) ? field.getName() : property.value();
    }

    private static Optional<Class<?>> elementOf(Type type) {
        if (type instanceof ParameterizedType parameterized
                && parameterized.getRawType() instanceof Class<?> raw
                && Collection.class.isAssignableFrom(raw)
                && parameterized.getActualTypeArguments()[0] instanceof Class<?> element) {
            return Optional.of(element);
        }
        return Optional.empty();
    }

    private static String typeName(Class<? extends PlanAmount> type) {
        return requireNonNull(TYPES.get(type), type::getName).type();
    }

    private static Map.Entry<Class<? extends PlanAmount>, AmountType> type(
            Class<? extends PlanAmount> type, String label, String help) {
        var name = Arrays.stream(
                        PlanAmount.class.getAnnotation(JsonSubTypes.class).value())
                .filter(subtype -> subtype.value() == type)
                .map(JsonSubTypes.Type::name)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(type + " has no _type"));
        return Map.entry(
                type, AmountType.builder().type(name).label(label).help(help).build());
    }

    @SafeVarargs
    private static Map<Class<? extends PlanAmount>, AmountType> types(
            Map.Entry<Class<? extends PlanAmount>, AmountType>... types) {
        var all = new LinkedHashMap<Class<? extends PlanAmount>, AmountType>();
        Arrays.stream(types).forEach(entry -> all.put(entry.getKey(), entry.getValue()));
        return unmodifiableMap(all);
    }
}
