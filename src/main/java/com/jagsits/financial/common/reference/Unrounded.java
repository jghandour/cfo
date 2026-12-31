package com.jagsits.financial.common.reference;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.WorkingMoney;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * A table's indexed amounts before rounding, which the next year is indexed from (ITA s. 117.1(1)(a), "but for
 * subsection (3)"; each statute's like it): its file's {@code unrounded} block, each amount at the path the table names
 * it by ({@link Amounts}), a working figure finer than a cent.
 */
@EqualsAndHashCode
@JsonDeserialize(using = Unrounded.Reader.class)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Unrounded {

    public static final Unrounded NONE = new Unrounded(Map.of());

    private final Map<String, WorkingMoney> byPath;

    /** Read token by token, so each figure is the decimal written, not a double's. */
    static final class Reader extends ValueDeserializer<Unrounded> {
        @Override
        public Unrounded deserialize(JsonParser parser, DeserializationContext context) {
            var byPath = new LinkedHashMap<String, WorkingMoney>();
            read("", parser, byPath);
            return new Unrounded(unmodifiableMap(byPath));
        }

        private static void read(String path, JsonParser parser, Map<String, WorkingMoney> into) {
            var token = parser.currentToken();
            if (token == JsonToken.START_OBJECT) {
                while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                    String name = parser.currentName();
                    parser.nextToken();
                    read(path.isEmpty() ? name : path + "." + name, parser, into);
                }
            } else if (token == JsonToken.START_ARRAY) {
                int i = 0;
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    read(path + "[" + i++ + "]", parser, into);
                }
            } else if (token != null && token.isNumeric()) {
                into.put(path, WorkingMoney.of(parser.getDecimalValue()));
            } else {
                throw new IllegalStateException("unrounded " + path + ": only amounts, found " + token);
            }
        }
    }

    /**
     * The table {@code map} makes, each amount it visits indexed by {@code factor} from its figure before rounding (the
     * published one where the block has none) and made money once as {@code indexing} rounds. Every figure in the
     * block is one of the table's amounts.
     */
    public <T> T indexed(Function<Amounts, T> map, Indexing indexing, Factor factor) {
        var found = new HashSet<String>();
        T indexed = map.apply((path, amount) -> {
            var before = byPath.get(path);
            if (before == null) {
                return indexing.indexed(amount, factor);
            }
            found.add(path);
            return indexing.indexed(before, factor);
        });
        if (found.size() != byPath.size()) {
            var unknown = new TreeSet<>(byPath.keySet());
            unknown.removeAll(found);
            throw new IllegalStateException("unrounded figures no amount of the table is: " + unknown);
        }
        return indexed;
    }
}
