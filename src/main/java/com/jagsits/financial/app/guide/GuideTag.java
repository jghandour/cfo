package com.jagsits.financial.app.guide;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.jspecify.annotations.Nullable;

/**
 * What a guide's {@code {…}} stands for: a figure from the reference data ({@code {ref <file>:<path> [scale=<n>]
 * [as=<format>]}}, {@code {year}} in the file the latest year's), one it doesn't hold ({@code {source "<where from>":
 * $3,000}}), an illustration ({@code {example $3,000}}, or {@code {example "<what it is>": 6%}}), an icon ({@code {icon
 * bi-question-circle}}) or a heading's id ({@code {#id}}). A backslash escapes a character in a figure's text.
 */
sealed interface GuideTag {

    /** A tag and where it ends in the text it was read from. */
    @Builder(toBuilder = true)
    record Match(GuideTag tag, int end) {}

    /** A figure the reference data holds, times {@code scale} (or 100 for a percent), shown as {@code format}. */
    @Builder(toBuilder = true)
    record Reference(String file, String path, @Nullable BigDecimal scale, Format format) implements GuideTag {

        public Reference {
            requireNonNull(file);
            requireNonNull(path);
            requireNonNull(format);
        }

        String show(BigDecimal value) {
            var shown = value.multiply(factor());
            shown = format.shift(shown);
            return format.prefix() + number(shown, format.grouped()) + format.suffix();
        }

        private BigDecimal factor() {
            if (scale != null) {
                return scale;
            }
            return format.percent() ? BigDecimal.valueOf(100) : BigDecimal.ONE;
        }

        private static String number(BigDecimal shown, boolean grouped) {
            var whole = shown.setScale(0, RoundingMode.DOWN);
            var fraction = shown.subtract(whole).doubleValue();
            var symbol = Math.abs(fraction - 1.0 / 3) < 0.001 ? "⅓" : Math.abs(fraction - 2.0 / 3) < 0.001 ? "⅔" : "";
            if (!symbol.isEmpty()) {
                return (whole.signum() == 0 ? "" : group(whole.toPlainString(), grouped)) + symbol;
            }
            return group(shown.stripTrailingZeros().toPlainString(), grouped);
        }

        private static String group(String number, boolean grouped) {
            if (!grouped) {
                return number;
            }
            int point = number.indexOf('.');
            var whole = point < 0 ? number : number.substring(0, point);
            var rest = point < 0 ? "" : number.substring(point);
            return whole.replaceAll("\\B(?=(\\d{3})+$)", ",") + rest;
        }
    }

    /** A figure written out where it stands, with where it's from or what it is. */
    @Builder(toBuilder = true)
    record Literal(Kind kind, @Nullable String label, String text) implements GuideTag {

        public Literal {
            requireNonNull(kind);
            requireNonNull(text);
        }

        enum Kind {
            SOURCE,
            EXAMPLE
        }
    }

    @Builder(toBuilder = true)
    record Icon(String name) implements GuideTag {}

    @Builder(toBuilder = true)
    record Anchor(String id) implements GuideTag {}

    /** How a figure is written; {@code shift} moves a thousands or millions figure into its unit. */
    @RequiredArgsConstructor
    enum Format {
        NUMBER("number", "", "", false, false, 0),
        DOLLARS("dollars", "$", "", true, false, 0),
        DOLLARS_MILLION("dollars-million", "$", " million", true, false, 6),
        DOLLARS_M("dollars-M", "$", "M", true, false, 6),
        PERCENT("percent", "", "%", false, true, 0),
        PLUS_PERCENT("plus-percent", "+", "%", false, true, 0),
        MINUS_PERCENT("minus-percent", "−", "%", false, true, 0);

        private final String token;

        @Getter(AccessLevel.PACKAGE)
        @Accessors(fluent = true)
        private final String prefix;

        @Getter(AccessLevel.PACKAGE)
        @Accessors(fluent = true)
        private final String suffix;

        @Getter(AccessLevel.PACKAGE)
        @Accessors(fluent = true)
        private final boolean grouped;

        @Getter(AccessLevel.PACKAGE)
        @Accessors(fluent = true)
        private final boolean percent;

        private final int places;

        BigDecimal shift(BigDecimal amount) {
            return amount.movePointLeft(places);
        }

        static Format of(String token) {
            return Arrays.stream(values())
                    .filter(format -> format.token.equals(token))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No figure format " + token));
        }
    }

    Pattern WORDS = Pattern.compile("\\s+");
    int LONGEST = 600;

    /** The tag that starts at {@code text[start]} (a brace), or none where what follows isn't one. */
    static Optional<Match> parse(CharSequence text, int start) {
        int end = closing(text, start);
        if (end < 0) {
            return Optional.empty();
        }
        var body = text.subSequence(start + 1, end - 1).toString().strip();
        return tag(body).map(tag -> Match.builder().tag(tag).end(end).build());
    }

    /** Where the brace at {@code start} closes (just after its closing brace), -1 if it doesn't soon enough. */
    private static int closing(CharSequence text, int start) {
        int depth = 0;
        for (int i = start; i < text.length() && i < start + LONGEST; i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i + 1;
            }
        }
        return -1;
    }

    private static Optional<GuideTag> tag(String body) {
        if (body.startsWith("#") && body.length() > 1 && !body.contains(" ")) {
            return Optional.of(Anchor.builder().id(body.substring(1)).build());
        }
        int space = body.indexOf(' ');
        if (space < 0) {
            return Optional.empty();
        }
        var rest = body.substring(space + 1).strip();
        return switch (body.substring(0, space)) {
            case "ref" -> Optional.of(reference(rest));
            case "icon" -> Optional.of(Icon.builder().name(rest).build());
            case "source" -> Optional.of(literal(Literal.Kind.SOURCE, rest));
            case "example" -> Optional.of(literal(Literal.Kind.EXAMPLE, rest));
            default -> Optional.empty();
        };
    }

    private static Reference reference(String rest) {
        var words = WORDS.split(rest, 0);
        int colon = words[0].lastIndexOf(':');
        var reference = Reference.builder()
                .file(words[0].substring(0, colon))
                .path(words[0].substring(colon + 1))
                .format(Format.NUMBER);
        for (int i = 1; i < words.length; i++) {
            if (words[i].startsWith("scale=")) {
                reference.scale(new BigDecimal(words[i].substring("scale=".length())));
            } else if (words[i].startsWith("as=")) {
                reference.format(Format.of(words[i].substring("as=".length())));
            } else {
                throw new IllegalArgumentException("Unknown option " + words[i] + " in {ref " + rest + "}");
            }
        }
        return reference.build();
    }

    private static Literal literal(Literal.Kind kind, String rest) {
        if (!rest.startsWith("\"")) {
            return Literal.builder().kind(kind).text(unescape(rest)).build();
        }
        var label = new StringBuilder();
        int i = 1;
        for (; i < rest.length() && rest.charAt(i) != '"'; i++) {
            label.append(rest.charAt(i) == '\\' ? rest.charAt(++i) : rest.charAt(i));
        }
        var text = rest.substring(Math.min(i + 1, rest.length())).strip();
        if (text.startsWith(":")) {
            text = text.substring(1).strip();
        }
        return Literal.builder()
                .kind(kind)
                .label(label.toString())
                .text(unescape(text))
                .build();
    }

    private static String unescape(String text) {
        return text.replaceAll("\\\\(.)", "$1");
    }
}
