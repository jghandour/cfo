import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.ext.yaml.front.matter.YamlFrontMatterExtension;
import com.vladsch.flexmark.formatter.Formatter;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.parser.ParserEmulationProfile;
import com.vladsch.flexmark.util.data.DataHolder;
import com.vladsch.flexmark.util.data.MutableDataSet;
import com.vladsch.flexmark.util.format.options.ListSpacing;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Formats the repository's Markdown (the docs, the guide, the scenarios' checked.md): paragraphs filled to 120 columns,
 * table columns lined up, lists indented to their content, as CommonMark with tables and front matter (how the guide's
 * renderer, app.guide.GuideHtml, reads it). The build runs it at process-sources (pom.xml, markdown-format): {@code apply}
 * rewrites the files that differ, {@code check} names them and fails (CI). Files already formatted are remembered by
 * their content's hash in target/, so a build reads them without parsing.
 *
 * <p>Two things flexmark can't be told are done around it: a line is never broken inside a code span, nor where the next
 * line would start with what reads as a list item, a quote or a heading ({@code +}, {@code 2026.}, {@code #}), which
 * flexmark would escape ({@code \+}); the space is held by a character no file uses, and given back after.
 */
public final class MarkdownFormat {

    private static final Set<String> SKIPPED =
            Set.of("target", "plans", ".worktrees", ".claude", ".git", "node_modules", "download");
    private static final char HELD = '\uE000';
    private static final Pattern CODE_SPAN = Pattern.compile("(`+)(?!`)(.+?)(?<!`)\\1(?!`)");
    private static final Pattern BEFORE_LEAD_IN =
            Pattern.compile("(?<=\\S) (?=(?:[-+*>]|#{1,6}|=+|\\d{1,9}[.)])(?:[ \\t]|$))", Pattern.MULTILINE);
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})");
    private static final Pattern SEPARATOR = Pattern.compile("^\\s*\\|(?:\\s*-+\\s*\\|)+\\s*$");
    private static final Pattern TAG_START = Pattern.compile("\\{(?:(?:ref|icon|source|example)\\s|#)");

    public static void main(String[] args) throws IOException {
        var check = args.length > 0 && args[0].equals("check");
        var root = Path.of(args.length > 1 ? args[1] : ".").toAbsolutePath().normalize();
        var cacheFile = root.resolve("target/markdown-format.cache");
        Map<String, String> cache = new ConcurrentHashMap<>();
        if (Files.exists(cacheFile)) {
            for (var line : Files.readAllLines(cacheFile)) {
                var tab = line.indexOf('\t');
                cache.put(line.substring(0, tab), line.substring(tab + 1));
            }
        }
        var options = options();
        var parser = Parser.builder(options).build();
        var formatter = Formatter.builder(options).build();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(f -> f.toString().endsWith(".md") && !skipped(root.relativize(f)))
                    .toList();
        }
        var changed = new TreeSet<String>();
        files.parallelStream().forEach(file -> {
            try {
                var name = root.relativize(file).toString();
                var text = Files.readString(file, StandardCharsets.UTF_8);
                var hash = Integer.toHexString(text.hashCode()) + ":" + text.length();
                if (hash.equals(cache.get(name))) {
                    return;
                }
                if (text.indexOf(HELD) >= 0) {
                    throw new IllegalStateException(name + " uses U+E000, the character the formatter holds spaces with");
                }
                var formatted = format(parser, formatter, text, name);
                if (formatted.equals(text)) {
                    cache.put(name, hash);
                    return;
                }
                synchronized (changed) {
                    changed.add(name);
                }
                if (!check) {
                    Files.writeString(file, formatted, StandardCharsets.UTF_8);
                    cache.put(name, Integer.toHexString(formatted.hashCode()) + ":" + formatted.length());
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        if (Files.isDirectory(cacheFile.getParent())) {
            Files.writeString(
                    cacheFile,
                    cache.entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .map(e -> e.getKey() + "\t" + e.getValue() + "\n")
                            .collect(Collectors.joining()));
        }
        changed.forEach(f -> System.out.println((check ? "Markdown not formatted: " : "Markdown formatted: ") + f));
        if (check && !changed.isEmpty()) {
            System.out.println("Run ./mvnw process-sources to format them.");
            System.exit(1);
        }
    }

    private static DataHolder options() {
        return new MutableDataSet()
                .set(Parser.EXTENSIONS, List.of(TablesExtension.create(), YamlFrontMatterExtension.create()))
                .set(Parser.PARSER_EMULATION_PROFILE, ParserEmulationProfile.COMMONMARK)
                .set(Formatter.RIGHT_MARGIN, 120)
                .set(Formatter.LIST_SPACING, ListSpacing.AS_IS)
                .set(Formatter.LIST_RENUMBER_ITEMS, false)
                .set(TablesExtension.FORMAT_TABLE_APPLY_COLUMN_ALIGNMENT, false)
                .set(TablesExtension.FORMAT_TABLE_TRIM_CELL_WHITESPACE, true)
                .toImmutable();
    }

    /**
     * The text formatted until a pass changes nothing: flexmark's first pass over a tight list holding fenced code leaves
     * what its second pass spaces out.
     */
    private static String format(Parser parser, Formatter formatter, String text, String name) {
        var current = text;
        for (int pass = 0; pass < 4; pass++) {
            var next = leftHeaders(formatter.render(parser.parse(held(current)))
                            .replace(HELD, ' ')
                            .stripTrailing())
                    + "\n";
            if (next.equals(current)) {
                return next;
            }
            current = next;
        }
        throw new IllegalStateException(name + " doesn't settle: each pass formats it differently");
    }

    /**
     * Each table's header cells set to the left, as its other cells are (flexmark centres a header whose column has no
     * alignment), by the separator row's pipes, under which the header's sit.
     */
    private static String leftHeaders(String text) {
        var lines = text.split("\n", -1);
        String fence = null;
        for (int i = 0; i + 1 < lines.length; i++) {
            var m = FENCE.matcher(lines[i]);
            if (fence == null && m.find()) {
                fence = m.group(1);
                continue;
            }
            if (fence != null) {
                if (lines[i].strip().startsWith(fence)) {
                    fence = null;
                }
                continue;
            }
            if (SEPARATOR.matcher(lines[i + 1]).matches()) {
                lines[i] = leftHeader(lines[i], lines[i + 1]);
            }
        }
        return String.join("\n", lines);
    }

    private static String leftHeader(String header, String separator) {
        if (header.length() != separator.length()) {
            return header;
        }
        var out = new StringBuilder();
        int start = -1;
        for (int i = 0; i < separator.length(); i++) {
            if (separator.charAt(i) != '|') {
                continue;
            }
            if (header.charAt(i) != '|') {
                return header;
            }
            if (start < 0) {
                out.append(header, 0, i + 1);
            } else {
                var width = i - start - 1;
                var cell = " " + header.substring(start + 1, i).strip();
                out.append(cell).append(" ".repeat(Math.max(0, width - cell.length()))).append('|');
            }
            start = i;
        }
        return out.append(header.substring(start + 1)).toString();
    }

    /** The text with the spaces a line mustn't break at held, outside fenced code. */
    private static String held(String text) {
        var out = new StringBuilder(text.length());
        String fence = null;
        for (var line : holdTags(text).split("\n", -1)) {
            if (out.length() > 0) {
                out.append('\n');
            }
            var m = FENCE.matcher(line);
            if (fence == null && m.find()) {
                fence = m.group(1);
                out.append(line);
            } else if (fence != null) {
                if (line.strip().startsWith(fence)) {
                    fence = null;
                }
                out.append(line);
            } else {
                out.append(holdLeadIns(holdCodeSpans(line)));
            }
        }
        return out.toString();
    }

    /**
     * The guide's tags ({@code {ref ...}}, {@code {source "..." : ...}}, app.guide.GuideTag) each kept on one line: the
     * guide reads a tag broken inside its quotes as text.
     */
    private static String holdTags(String text) {
        var out = new StringBuilder(text);
        var start = TAG_START.matcher(text);
        while (start.find()) {
            int depth = 0;
            for (int i = start.start(); i < text.length() && i < start.start() + 600; i++) {
                char c = text.charAt(i);
                if (c == '\\') {
                    i++;
                } else if (c == '{') {
                    depth++;
                } else if (c == '}' && --depth == 0) {
                    for (int j = start.start(); j < i; j++) {
                        if (text.charAt(j) == ' ' || text.charAt(j) == '\n') {
                            out.setCharAt(j, HELD);
                        }
                    }
                    break;
                }
            }
        }
        return out.toString();
    }

    private static String holdCodeSpans(String line) {
        return CODE_SPAN
                .matcher(line)
                .replaceAll(m -> Matcher.quoteReplacement(m.group(1) + m.group(2).replace(' ', HELD) + m.group(1)));
    }

    private static String holdLeadIns(String line) {
        return BEFORE_LEAD_IN.matcher(line).replaceAll(String.valueOf(HELD));
    }

    private static boolean skipped(Path relative) {
        for (var part : relative) {
            if (SKIPPED.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }
}
