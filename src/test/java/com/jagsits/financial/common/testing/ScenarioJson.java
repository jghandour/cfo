package com.jagsits.financial.common.testing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Set;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/**
 * A scenario's expected response brought up to the actual one, laid out as the files are (two-space indent, one value a
 * line, {@code "key": value}, empty objects and lists as {@code {}} and {@code []}): what's the same stays as written
 * (its keys' order, a set's order, a number within the tolerance), so the file's diff is only what changed.
 */
public final class ScenarioJson {

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build();

    private ScenarioJson() {}

    /**
     * The expected response brought up to the actual one.
     *
     * @param ignored the paths (dotted, no indexes) the comparison ignores: kept as written
     * @param sets    the paths of lists whose order means nothing
     */
    public static String updated(
            String expected, String actual, Set<String> ignored, Set<String> sets, BigDecimal tolerance) {
        return format(MAPPER.writeValueAsString(merged(expected, actual, ignored, sets, tolerance)));
    }

    private static JsonNode merged(
            String expected, String actual, Set<String> ignored, Set<String> sets, BigDecimal tolerance) {
        return merge(MAPPER.readTree(expected), MAPPER.readTree(actual), "", ignored, sets, tolerance);
    }

    private static JsonNode merge(
            JsonNode expected,
            JsonNode actual,
            String path,
            Set<String> ignored,
            Set<String> sets,
            BigDecimal tolerance) {
        if (ignored.contains(path)) {
            return expected;
        }
        if (expected.isObject() && actual.isObject()) {
            var merged = MAPPER.createObjectNode();
            expected.properties().forEach(e -> {
                var value = actual.get(e.getKey());
                if (value != null) {
                    merged.set(
                            e.getKey(), merge(e.getValue(), value, child(path, e.getKey()), ignored, sets, tolerance));
                }
            });
            actual.properties().forEach(e -> {
                if (!merged.has(e.getKey()) && !ignored.contains(child(path, e.getKey()))) {
                    merged.set(e.getKey(), e.getValue());
                }
            });
            return merged;
        }
        if (expected.isArray() && actual.isArray()) {
            if (sets.contains(path)) {
                return sameMembers((ArrayNode) expected, (ArrayNode) actual) ? expected : actual;
            }
            if (expected.size() != actual.size()) {
                return actual;
            }
            var merged = MAPPER.createArrayNode();
            for (int i = 0; i < expected.size(); i++) {
                merged.add(merge(expected.get(i), actual.get(i), path, ignored, sets, tolerance));
            }
            return merged;
        }
        if (expected.isNumber() && actual.isNumber() && withinTolerance(expected, actual, tolerance)) {
            return expected;
        }
        return actual;
    }

    private static boolean sameMembers(ArrayNode expected, ArrayNode actual) {
        if (expected.size() != actual.size()) {
            return false;
        }
        var left = new ArrayList<JsonNode>();
        expected.forEach(left::add);
        for (var member : actual) {
            if (!left.remove(member)) {
                return false;
            }
        }
        return true;
    }

    private static String child(String path, String key) {
        return path.isEmpty() ? key : path + "." + key;
    }

    private static boolean withinTolerance(JsonNode expected, JsonNode actual, BigDecimal tolerance) {
        return expected.decimalValue().subtract(actual.decimalValue()).abs().compareTo(tolerance) <= 0;
    }

    static String format(String compact) {
        var out = new StringBuilder(compact.length() * 2);
        int depth = 0;
        boolean inString = false;
        for (int i = 0; i < compact.length(); i++) {
            char c = compact.charAt(i);
            if (inString) {
                out.append(c);
                if (c == '\\') {
                    out.append(compact.charAt(++i));
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            switch (c) {
                case '"' -> {
                    inString = true;
                    out.append(c);
                }
                case '{', '[' -> {
                    char close = c == '{' ? '}' : ']';
                    if (i + 1 < compact.length() && compact.charAt(i + 1) == close) {
                        out.append(c).append(close);
                        i++;
                    } else {
                        out.append(c);
                        newline(out, ++depth);
                    }
                }
                case '}', ']' -> {
                    newline(out, --depth);
                    out.append(c);
                }
                case ',' -> {
                    out.append(c);
                    newline(out, depth);
                }
                case ':' -> out.append(": ");
                default -> {
                    if (!Character.isWhitespace(c)) {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('\n').toString();
    }

    private static void newline(StringBuilder out, int depth) {
        out.append('\n').repeat("  ", depth);
    }
}
