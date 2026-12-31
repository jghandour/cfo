package com.jagsits.financial.common.form;

import com.jagsits.financial.common.Money;
import java.lang.reflect.AnnotatedElement;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonPOJOBuilder;

/**
 * Reads a {@link Money}, taken as its form has it written: rounded half up to the cent, or on a property with
 * {@link FormLine}s, or a {@link FormLineByJurisdiction} (the precision its jurisdictions' lines share), to the line's
 * precision (the finer of its lines' where they differ), the amount moved recorded for the response's warnings
 * ({@link AmountsTaken}). The precision is settled once, when Jackson builds the property's deserializer: a property
 * without a line keeps the plain one, in cents.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class FormMoneyDeserializer extends ValueDeserializer<Money> {

    private static final FormMoneyDeserializer PLAIN = new FormMoneyDeserializer(Precision.CENTS);
    private static final FormMoneyDeserializer DOLLARS = new FormMoneyDeserializer(Precision.DOLLARS);

    private final Precision precision;

    /** For Jackson: the plain one, which {@code createContextual} replaces where a property has lines. */
    public FormMoneyDeserializer() {
        this(Precision.CENTS);
    }

    @Override
    public ValueDeserializer<?> createContextual(DeserializationContext context, @Nullable BeanProperty property) {
        if (property == null) {
            return PLAIN;
        }
        var lines = precisionsOf(property);
        return lines.isEmpty() || lines.contains(Precision.CENTS) ? PLAIN : DOLLARS;
    }

    /**
     * The precisions of the property's lines; a built request's setter is the builder's, so with none there the field
     * of the class the builder is nested in (Lombok's {@code @Jacksonized @Builder}, {@code @SuperBuilder}), which has
     * them. Only a builder's: another nested type's property (a record in a request class) is its own, whatever the
     * fields of the class it is nested in are named.
     */
    private static List<Precision> precisionsOf(BeanProperty property) {
        var own = property.getAnnotation(FormLine.class);
        var several = property.getAnnotation(FormLine.List.class);
        var byJurisdiction = property.getAnnotation(FormLineByJurisdiction.class);
        if (own != null || several != null || byJurisdiction != null) {
            var lines = own != null ? new FormLine[] {own} : several != null ? several.value() : new FormLine[0];
            return precisions(lines, byJurisdiction);
        }
        var member = property.getMember();
        if (member == null) {
            return List.of();
        }
        var builder = member.getDeclaringClass();
        var built = builder.getEnclosingClass();
        if (built == null || !isBuilderOf(builder, built)) {
            return List.of();
        }
        for (Class<?> type = built; type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                AnnotatedElement field = type.getDeclaredField(property.getName());
                return precisions(
                        field.getAnnotationsByType(FormLine.class), field.getAnnotation(FormLineByJurisdiction.class));
            } catch (NoSuchFieldException e) {
                // a @SuperBuilder's field may be its superclass's
            }
        }
        return List.of();
    }

    private static List<Precision> precisions(FormLine[] lines, @Nullable FormLineByJurisdiction byJurisdiction) {
        var precisions = Arrays.stream(lines).map(FormLine::precision);
        return (byJurisdiction == null ? precisions : Stream.concat(precisions, Stream.of(byJurisdiction.precision())))
                .toList();
    }

    /** Lombok names a class's builder after it ({@code <Class>Builder}, a {@code @SuperBuilder}'s implementation too). */
    private static boolean isBuilderOf(Class<?> builder, Class<?> built) {
        return builder.getSimpleName().startsWith(built.getSimpleName() + "Builder")
                || builder.isAnnotationPresent(JsonPOJOBuilder.class);
    }

    @Override
    public Money deserialize(JsonParser parser, DeserializationContext context) {
        BigDecimal typed = context.readValue(parser, BigDecimal.class);
        var step = precision.getIncrement().amount();
        var taken = Money.of(typed.divide(step, 0, RoundingMode.HALF_UP).multiply(step));
        if (taken.amount().compareTo(typed) != 0) {
            AmountsTaken.record(context, AmountsTaken.path(parser.streamReadContext()), typed, taken.amount());
        }
        return taken;
    }
}
