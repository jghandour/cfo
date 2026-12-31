package com.jagsits.financial.common.specification;

import java.lang.reflect.Constructor;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A model's case read back from its record's {@code toString}, as a survey prints the case it found (the comparison's
 * {@code SURVEY ... IN <case>}): each record's components by their declared types, so a case seen once is a fixture.
 */
public final class RecordText {

    private RecordText() {}

    public static <T> T read(String text, Class<T> type) {
        var reader = new RecordText.Reader(text.strip());
        return type.cast(reader.value(type));
    }

    private static final class Reader {
        private final String text;
        private int at;

        Reader(String text) {
            this.text = text;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        Object value(Type type) {
            if (text.startsWith("null", at) && !Character.isLetterOrDigit(charAt(at + 4))) {
                at += 4;
                return null;
            }
            Class<?> raw = raw(type);
            if (List.class.isAssignableFrom(raw) || Set.class.isAssignableFrom(raw)) {
                Type element = ((ParameterizedType) type).getActualTypeArguments()[0];
                var items = new ArrayList<Object>();
                expect('[');
                while (charAt(at) != ']') {
                    items.add(value(element));
                    comma();
                }
                at++;
                return Set.class.isAssignableFrom(raw) ? new LinkedHashSet<>(items) : items;
            }
            if (Map.class.isAssignableFrom(raw)) {
                Type[] kv = ((ParameterizedType) type).getActualTypeArguments();
                var map = new LinkedHashMap<Object, Object>();
                expect('{');
                while (charAt(at) != '}') {
                    Object key = scalar(raw(kv[0]), token("="));
                    expect('=');
                    map.put(key, value(kv[1]));
                    comma();
                }
                at++;
                return map;
            }
            if (raw.isRecord() || raw.isInterface()) {
                return record(raw);
            }
            return scalar(raw, token(",]}"));
        }

        private Object record(Class<?> declared) {
            int bracket = text.indexOf('[', at);
            String name = text.substring(at, bracket);
            Class<?> raw = declared;
            if (!raw.getSimpleName().equals(name)) {
                raw = java.util.Arrays.stream(declared.getPermittedSubclasses())
                        .filter(c -> c.getSimpleName().equals(name))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(name + " isn't a " + declared));
            }
            at = bracket + 1;
            RecordComponent[] components = raw.getRecordComponents();
            var args = new Object[components.length];
            var types = new Class<?>[components.length];
            for (int i = 0; i < components.length; i++) {
                var c = components[i];
                types[i] = c.getType();
                if (charAt(at) == ']') {
                    args[i] = absent(types[i]);
                    continue;
                }
                expectWord(c.getName() + "=");
                args[i] = value(c.getGenericType());
                comma();
            }
            expect(']');
            try {
                Constructor<?> constructor = raw.getDeclaredConstructor(types);
                constructor.setAccessible(true);
                return constructor.newInstance(args);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(raw + " at " + at, e);
            }
        }

        private static @Nullable Object absent(Class<?> raw) {
            if (List.class.isAssignableFrom(raw)) {
                return List.of();
            }
            if (Set.class.isAssignableFrom(raw)) {
                return Set.of();
            }
            if (Map.class.isAssignableFrom(raw)) {
                return Map.of();
            }
            if (raw == boolean.class) {
                return false;
            }
            if (raw == int.class) {
                return 0;
            }
            if (raw == long.class) {
                return 0L;
            }
            return null;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private static Object scalar(Class<?> raw, String token) {
            if (raw == BigDecimal.class) {
                return new BigDecimal(token);
            }
            if (raw == LocalDate.class) {
                return LocalDate.parse(token);
            }
            if (raw == Year.class) {
                return Year.parse(token);
            }
            if (raw == YearMonth.class) {
                return YearMonth.parse(token);
            }
            if (raw == int.class || raw == Integer.class) {
                return Integer.valueOf(token);
            }
            if (raw == long.class || raw == Long.class) {
                return Long.valueOf(token);
            }
            if (raw == boolean.class || raw == Boolean.class) {
                return Boolean.valueOf(token);
            }
            if (raw.isEnum()) {
                return Enum.valueOf((Class) raw, token);
            }
            if (raw == String.class) {
                return token;
            }
            throw new IllegalArgumentException("can't read " + raw + " from " + token);
        }

        private String token(String ends) {
            int start = at;
            while (at < text.length() && ends.indexOf(text.charAt(at)) < 0) {
                at++;
            }
            return text.substring(start, at).strip();
        }

        private void comma() {
            if (text.startsWith(", ", at)) {
                at += 2;
            }
        }

        private void expect(char c) {
            if (charAt(at) != c) {
                throw new IllegalArgumentException("expected " + c + " at " + at + ": " + around());
            }
            at++;
        }

        private void expectWord(String word) {
            if (!text.startsWith(word, at)) {
                throw new IllegalArgumentException("expected " + word + " at " + at + ": " + around());
            }
            at += word.length();
        }

        private String around() {
            return text.substring(Math.max(0, at - 40), Math.min(text.length(), at + 40));
        }

        private char charAt(int i) {
            return i < text.length() ? text.charAt(i) : 0;
        }

        private static Class<?> raw(Type type) {
            return type instanceof ParameterizedType p ? (Class<?>) p.getRawType() : (Class<?>) type;
        }
    }
}
