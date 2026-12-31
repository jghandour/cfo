package com.jagsits.financial.app;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * Strict path resolver for a projection scenario's {@code expected.json} (docs/testing.md, Scenarios).
 *
 * <p>Segments are separated by {@code .} outside brackets:
 *
 * <ul>
 *   <li>{@code field}: object property (must exist on an object node).
 *   <li>{@code ['field']} or {@code ["field"]}: object property whose key contains {@code .} or brackets.
 *   <li>{@code array[k1=v1,k2=v2]}: unique element of an array where every {@code k} (itself a dotted path within the
 *       element) equals {@code v} as text; fails on zero or multiple matches.
 *   <li>{@code array[0]}: element at index (only where the list has no key); fails if out of bounds.
 * </ul>
 *
 * <p>A path that resolves to nothing fails rather than returning missing/null, so a renamed or removed field is caught
 * immediately.
 */
final class ExpectedPath {

    private ExpectedPath() {}

    static JsonNode resolve(JsonNode root, String path) {
        if (path.isBlank()) {
            throw new AssertionError("expected.json path must not be blank");
        }
        var current = root;
        var steps = parse(path);
        var traversed = new StringBuilder();
        for (var step : steps) {
            if (!traversed.isEmpty() && !step.startsWith("[")) {
                traversed.append('.');
            }
            traversed.append(step);
            current = applyStep(current, step, traversed.toString(), path);
        }
        return current;
    }

    private static List<String> parse(String path) {
        var steps = new ArrayList<String>();
        var buf = new StringBuilder();
        int i = 0;
        while (i < path.length()) {
            char c = path.charAt(i);
            if (c == '.') {
                if (!buf.isEmpty()) {
                    steps.add(buf.toString());
                    buf.setLength(0);
                }
                i++;
            } else if (c == '[') {
                if (!buf.isEmpty()) {
                    steps.add(buf.toString());
                    buf.setLength(0);
                }
                int close = findClosingBracket(path, i);
                steps.add(path.substring(i, close + 1));
                i = close + 1;
            } else {
                buf.append(c);
                i++;
            }
        }
        if (!buf.isEmpty()) {
            steps.add(buf.toString());
        }
        return steps;
    }

    private static int findClosingBracket(String path, int open) {
        char quote = 0;
        for (int i = open + 1; i < path.length(); i++) {
            char c = path.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == ']') {
                return i;
            }
        }
        throw new AssertionError("Unclosed '[' in path: " + path);
    }

    private static JsonNode applyStep(JsonNode node, String step, String traversed, String fullPath) {
        if (step.startsWith("[")) {
            var inner = step.substring(1, step.length() - 1);
            if ((inner.startsWith("'") && inner.endsWith("'")) || (inner.startsWith("\"") && inner.endsWith("\""))) {
                var key = inner.substring(1, inner.length() - 1);
                return objectProperty(node, key, traversed, fullPath);
            }
            if (!node.isArray()) {
                throw new AssertionError("Expected array at '%s' (in '%s'), found %s"
                        .formatted(traversed, fullPath, node.getNodeType()));
            }
            if (inner.contains("=")) {
                return selectByKey(node, inner, traversed, fullPath);
            }
            int index;
            try {
                index = Integer.parseInt(inner);
            } catch (NumberFormatException e) {
                throw new AssertionError(
                        "Invalid array selector '%s' at '%s' (in '%s')".formatted(step, traversed, fullPath));
            }
            if (index < 0 || index >= node.size()) {
                throw new AssertionError("Array index %d out of bounds (size %d) at '%s' (in '%s')"
                        .formatted(index, node.size(), traversed, fullPath));
            }
            return node.get(index);
        }
        return objectProperty(node, step, traversed, fullPath);
    }

    private static JsonNode objectProperty(JsonNode node, String key, String traversed, String fullPath) {
        if (!node.isObject() || !node.has(key)) {
            throw new AssertionError("Missing property '%s' at '%s' (in '%s')".formatted(key, traversed, fullPath));
        }
        return node.get(key);
    }

    private static JsonNode selectByKey(JsonNode array, String selector, String traversed, String fullPath) {
        var predicates = selector.split(",", -1);
        var keys = new String[predicates.length];
        var values = new String[predicates.length];
        for (int i = 0; i < predicates.length; i++) {
            int eq = predicates[i].indexOf('=');
            if (eq <= 0) {
                throw new AssertionError("Invalid key selector '%s' in '%s'".formatted(selector, fullPath));
            }
            keys[i] = predicates[i].substring(0, eq).trim();
            values[i] = predicates[i].substring(eq + 1).trim();
        }
        JsonNode matched = null;
        int matches = 0;
        for (var element : array) {
            if (matchesAll(element, keys, values)) {
                matched = element;
                matches++;
            }
        }
        if (matches == 0) {
            throw new AssertionError(
                    "No element matched [%s] at '%s' (in '%s')".formatted(selector, traversed, fullPath));
        }
        if (matches > 1) {
            throw new AssertionError(
                    "%d elements matched [%s] at '%s' (in '%s')".formatted(matches, selector, traversed, fullPath));
        }
        return matched;
    }

    private static boolean matchesAll(JsonNode element, String[] keys, String[] values) {
        for (int i = 0; i < keys.length; i++) {
            var cur = element;
            for (var part : keys[i].split("\\.", -1)) {
                if (!cur.isObject() || !cur.has(part)) {
                    return false;
                }
                cur = cur.get(part);
            }
            if (!cur.isValueNode() || !scalarText(cur).equals(values[i])) {
                return false;
            }
        }
        return true;
    }

    static String scalarText(JsonNode node) {
        if (node.isString()) {
            return node.stringValue();
        }
        if (node.isNumber()) {
            return node.decimalValue().stripTrailingZeros().toPlainString();
        }
        if (node.isBoolean()) {
            return Boolean.toString(node.booleanValue());
        }
        return node.asString();
    }
}
