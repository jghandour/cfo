package com.jagsits.financial.app;

import com.jagsits.financial.common.id.Id;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Negative;
import jakarta.validation.constraints.NegativeOrZero;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What a field's annotations say of its schema, which the API's spec takes the way its validation
 * reads them and not the way swagger does: a field's {@code required}, its bounds
 * ({@code @Positive} is above zero, not from it) and its sizes, through {@link AmountSources.Annotations}.
 */
public final class FieldRules {

    private FieldRules() {}

    /**
     * What validation requires: a field it holds non-null that the builder doesn't default (or that requires at least
     * one element, even when defaulted empty) and nothing fills in first (a {@code @Nullable} one is: an age from a
     * birth date). Lombok writes a {@code @Builder.Default}'s value into a static {@code $default$<field>} method, the
     * only trace it leaves at run time.
     */
    public static boolean required(AmountSources.Annotations annotations, Field field) {
        var size = annotations.get(Size.class);
        boolean isContainer = isList(field.getType()) || Map.class.isAssignableFrom(field.getType());
        boolean requiresElements =
                isContainer && (annotated(annotations, NotEmpty.class) || (size != null && size.min() >= 1));
        boolean notNull = (annotated(annotations, NotNull.class)
                        || annotated(annotations, NotBlank.class)
                        || annotated(annotations, NotEmpty.class))
                && !field.getAnnotatedType().isAnnotationPresent(Nullable.class);
        String defaulted = "$default$" + field.getName();
        boolean hasDefault = Arrays.stream(field.getDeclaringClass().getDeclaredMethods())
                .anyMatch(m -> m.getName().equals(defaulted));
        return (notNull && !hasDefault) || (requiresElements && (notNull || hasDefault));
    }

    public static @Nullable BigDecimal inclusiveMinimum(AmountSources.Annotations annotations) {
        var min = annotations.get(Min.class);
        if (min != null) {
            return BigDecimal.valueOf(min.value());
        }
        var decimal = annotations.get(DecimalMin.class);
        if (decimal != null && decimal.inclusive()) {
            return new BigDecimal(decimal.value());
        }
        return annotated(annotations, PositiveOrZero.class) ? BigDecimal.ZERO : null;
    }

    public static @Nullable BigDecimal inclusiveMaximum(AmountSources.Annotations annotations) {
        var max = annotations.get(Max.class);
        if (max != null) {
            return BigDecimal.valueOf(max.value());
        }
        var decimal = annotations.get(DecimalMax.class);
        if (decimal != null && decimal.inclusive()) {
            return new BigDecimal(decimal.value());
        }
        return annotated(annotations, NegativeOrZero.class) ? BigDecimal.ZERO : null;
    }

    public static @Nullable BigDecimal exclusiveMinimum(AmountSources.Annotations annotations) {
        var decimal = annotations.get(DecimalMin.class);
        if (decimal != null && !decimal.inclusive()) {
            return new BigDecimal(decimal.value());
        }
        return annotated(annotations, Positive.class) ? BigDecimal.ZERO : null;
    }

    public static @Nullable BigDecimal exclusiveMaximum(AmountSources.Annotations annotations) {
        var decimal = annotations.get(DecimalMax.class);
        if (decimal != null && !decimal.inclusive()) {
            return new BigDecimal(decimal.value());
        }
        return annotated(annotations, Negative.class) ? BigDecimal.ZERO : null;
    }

    /** A list or array: the sizes are its number of items. */
    public static boolean isList(Class<?> type) {
        return Collection.class.isAssignableFrom(type) || type.isArray();
    }

    /** A string or an id (its string): the sizes are its length. */
    public static boolean isString(Class<?> type) {
        return CharSequence.class.isAssignableFrom(type) || Id.class.isAssignableFrom(type);
    }

    /** A list's fewest items or a string's shortest length: {@code @Size}'s min, else one where it can't be empty. */
    public static @Nullable Integer leastSize(AmountSources.Annotations annotations) {
        var size = annotations.get(Size.class);
        if (size != null && size.min() > 0) {
            return size.min();
        }
        return annotated(annotations, NotEmpty.class) || annotated(annotations, NotBlank.class) ? 1 : null;
    }

    public static @Nullable Integer mostSize(AmountSources.Annotations annotations) {
        var size = annotations.get(Size.class);
        return size != null && size.max() != Integer.MAX_VALUE ? size.max() : null;
    }

    private static boolean annotated(AmountSources.Annotations annotations, Class<? extends Annotation> type) {
        return annotations.get(type) != null;
    }
}
