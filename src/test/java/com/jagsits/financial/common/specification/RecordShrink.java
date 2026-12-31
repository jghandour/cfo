package com.jagsits.financial.common.specification;

import java.util.ArrayList;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A case a survey printed ({@link RecordText}), shrunk by its text: each record to null, each list element dropped,
 * each number to nil or its whole dollars, a step kept where {@code check} still finds what's sought (non-null).
 */
public final class RecordShrink {

    private static final Pattern NUMBER = Pattern.compile("(?<=[=\\[ {])-?[0-9]+(\\.[0-9]+)?(?=[,\\]}])");
    private static final Pattern RECORD = Pattern.compile("(?<==)[A-Z][A-Za-z]*\\[");

    private RecordShrink() {}

    /** The text shrunk while {@code check} finds a difference in it. */
    public static String shrunk(String text, Function<String, @Nullable String> check) {
        boolean moved = true;
        while (moved) {
            moved = false;
            // Records to null.
            var m = RECORD.matcher(text);
            var starts = new ArrayList<Integer>();
            while (m.find()) {
                starts.add(m.start());
            }
            for (int k = starts.size() - 1; k >= 0; k--) {
                int s = starts.get(k);
                if (s >= text.length()) {
                    continue;
                }
                int end = close(text, text.indexOf('[', s));
                String tried = text.substring(0, s) + "null" + text.substring(end + 1);
                if (check.apply(tried) != null) {
                    text = tried;
                    moved = true;
                }
            }
            // List elements dropped.
            for (int i = text.length() - 1; i >= 0; i--) {
                if (text.charAt(i) != '[' || i == 0 || text.charAt(i - 1) != '=') {
                    continue;
                }
                int end = close(text, i);
                var parts = split(text.substring(i + 1, end));
                for (int p = parts.size() - 1; p >= 0 && parts.size() > 0; p--) {
                    var less = new ArrayList<>(parts);
                    less.remove(p);
                    String tried = text.substring(0, i + 1) + String.join(", ", less) + text.substring(end);
                    if (check.apply(tried) != null) {
                        text = tried;
                        parts = less;
                        end = close(text, i);
                        moved = true;
                    }
                }
            }
            // Numbers to nil, then whole.
            var numbers = NUMBER.matcher(text);
            var spans = new ArrayList<int[]>();
            while (numbers.find()) {
                spans.add(new int[] {numbers.start(), numbers.end()});
            }
            for (int k = spans.size() - 1; k >= 0; k--) {
                int[] sp = spans.get(k);
                String old = text.substring(sp[0], sp[1]);
                for (String to : new String[] {"0", wholeOf(old)}) {
                    if (to.equals(old)) {
                        continue;
                    }
                    String tried = text.substring(0, sp[0]) + to + text.substring(sp[1]);
                    if (check.apply(tried) != null) {
                        text = tried;
                        moved = true;
                        break;
                    }
                }
            }
        }
        return text;
    }

    private static String wholeOf(String n) {
        int dot = n.indexOf('.');
        return dot < 0 ? n : n.substring(0, dot);
    }

    private static int close(String text, int open) {
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        throw new IllegalArgumentException("unclosed at " + open);
    }

    private static java.util.List<String> split(String inside) {
        var parts = new ArrayList<String>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < inside.length(); i++) {
            char c = inside.charAt(i);
            if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(inside.substring(start, i).strip());
                start = i + 1;
            }
        }
        if (!inside.isBlank()) {
            parts.add(inside.substring(start).strip());
        }
        return parts;
    }
}
