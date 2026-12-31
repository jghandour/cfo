package com.jagsits.financial.app.guide;

import static java.util.Comparator.comparingInt;
import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.Maps;
import java.math.BigDecimal;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import lombok.Builder;
import org.commonmark.ext.front.matter.YamlFrontMatterVisitor;
import org.commonmark.node.Node;
import org.jspecify.annotations.Nullable;

/**
 * The sections of {@code guide/<area>/<name>.md}, parsed again only when a file's text has changed: the files are read
 * for each request (55 small ones), so an edit shows without a build where they're read from disk.
 */
final class DefaultGuide implements Guide {

    private static final String FRONT_MATTER_END = "\n---\n";
    private static final Pattern SECTION_LINK = Pattern.compile("]\\(\\.\\./([a-z]+)/([a-z0-9-]+)\\.md(#[^)]*)?\\)");
    private static final String FIELDS = "## Fields";
    private static final Pattern FIELD = Pattern.compile("- `([A-Za-z0-9_.]+)`:(.*)");
    private static final Map<String, String> AREAS = areaTitles();
    private static final List<String> AREA_ORDER = List.copyOf(AREAS.keySet());

    private final Supplier<Map<String, String>> files;
    private final Supplier<Map<String, String>> scopeFiles;
    private final ReferenceFigures figures;
    private final GuideHtml html;
    private final Cache<Sources, Parsed> parsedCache =
            Caffeine.newBuilder().maximumSize(1).build();

    @Builder(toBuilder = true)
    private record Sources(Map<String, String> guideTexts, Map<String, String> scopeTexts) {

        Sources {
            guideTexts = Maps.copyOf(guideTexts);
            scopeTexts = Maps.copyOf(scopeTexts);
        }
    }

    @Builder(toBuilder = true)
    private record Loaded(
            String body, Node document, @Nullable String scopeHtml, boolean forPage) {}

    @Builder(toBuilder = true)
    private record Parsed(Map<GuideSection, Loaded> loaded, List<GuideSection> sections) {

        Parsed {
            loaded = Maps.copyOf(loaded);
            sections = List.copyOf(sections);
        }
    }

    DefaultGuide(Supplier<Map<String, String>> files, ReferenceFigures figures) {
        this(files, Map::of, figures);
    }

    DefaultGuide(
            Supplier<Map<String, String>> files, Supplier<Map<String, String>> scopeFiles, ReferenceFigures figures) {
        this.files = files;
        this.scopeFiles = scopeFiles;
        this.figures = figures;
        html = new GuideHtml(figures);
        var initial = Sources.builder()
                .guideTexts(files.get())
                .scopeTexts(scopeFiles.get())
                .build();
        parsedCache.put(initial, parse(initial));
    }

    private Parsed current() {
        var sources = Sources.builder()
                .guideTexts(files.get())
                .scopeTexts(scopeFiles.get())
                .build();
        return requireNonNull(parsedCache.get(sources, this::parse));
    }

    private Parsed parse(Sources sources) {
        var scope = ScopeCatalog.load(sources.scopeTexts());
        var loaded = new LinkedHashMap<GuideSection, Loaded>();
        sources.guideTexts().forEach((url, text) -> read(loaded, url, text, scope));
        return Parsed.builder()
                .loaded(loaded)
                .sections(loaded.keySet().stream()
                        .sorted(comparingInt((GuideSection section) -> AREA_ORDER.indexOf(section.area()))
                                .thenComparingInt(GuideSection::order))
                        .toList())
                .build();
    }

    private static Map<String, String> areaTitles() {
        var areas = new LinkedHashMap<String, String>();
        areas.put("general", "Using the planner");
        areas.put("planning", "The plan");
        areas.put("personal", "Personal calculators");
        areas.put("corporate", "Corporate calculators");
        areas.put("payroll", "Payroll");
        areas.put("hst", "HST");
        areas.put("estate", "Estate");
        areas.put("capital", "Capital property");
        areas.put("realty", "Real property");
        areas.put("accounting", "Accounting");
        return areas;
    }

    private void read(Map<GuideSection, Loaded> loaded, String url, String text, ScopeCatalog scope) {
        var parts = url.substring(0, url.length() - ".md".length()).split("/", 0);
        var area = parts[parts.length - 2];
        var name = parts[parts.length - 1];
        if (!AREAS.containsKey(area)) {
            throw new IllegalStateException("Not an area of the guide: " + url);
        }
        var document = html.parse(text);
        var data = frontMatter(document);
        var end = text.indexOf(FRONT_MATTER_END, 1);
        var section = GuideSection.builder()
                .area(area)
                .name(name)
                .title(single(data, "title", url))
                .order(Integer.parseInt(single(data, "order", url)))
                .operations(data.getOrDefault("operations", List.of()))
                .build();
        var body = text.substring(end + FRONT_MATTER_END.length()).stripLeading();
        var scopeMarkdown = scope.markdownFor(section);
        if (scopeMarkdown.isPresent()) {
            body = body.stripTrailing() + "\n\n" + scopeMarkdown.get();
        }
        GuideHtml.stripFields(document);
        var scopeHtml = scope.htmlFor(section, html::renderInline).orElse(null);
        boolean forPage = GuideHtml.hasPageContent(document) || scopeHtml != null;
        loaded.put(
                section,
                Loaded.builder()
                        .body(body)
                        .document(document)
                        .scopeHtml(scopeHtml)
                        .forPage(forPage)
                        .build());
    }

    private static Map<String, List<String>> frontMatter(Node document) {
        var visitor = new YamlFrontMatterVisitor();
        document.accept(visitor);
        return visitor.getData();
    }

    private static String single(Map<String, List<String>> data, String key, String url) {
        var values = data.getOrDefault(key, List.of());
        if (values.size() != 1) {
            throw new IllegalStateException(url + " needs one " + key + " in its front matter");
        }
        return values.getFirst();
    }

    @Override
    public List<GuideSection> sections() {
        return current().sections();
    }

    @Override
    public List<GuideSection> pageSections() {
        var parsed = current();
        return parsed.sections().stream()
                .filter(section -> Maps.getRequired(parsed.loaded(), section).forPage())
                .toList();
    }

    @Override
    public List<Area> areas() {
        var present = sections().stream().map(GuideSection::area).distinct().toList();
        return AREAS.entrySet().stream()
                .filter(area -> present.contains(area.getKey()))
                .map(area -> Area.builder()
                        .name(area.getKey())
                        .title(area.getValue())
                        .build())
                .toList();
    }

    @Override
    public Optional<GuideSection> section(String area, String name) {
        return sections().stream()
                .filter(section -> section.area().equals(area) && section.name().equals(name))
                .findFirst();
    }

    @Override
    public Optional<GuideSection> documenting(String operationId) {
        return sections().stream()
                .filter(section -> section.operations().contains(operationId))
                .findFirst();
    }

    @Override
    public Map<String, String> fields() {
        var fields = new LinkedHashMap<String, String>();
        for (var section : sections()) {
            var inFields = false;
            String key = null;
            for (var line : markdown(section).split("\n", 0)) {
                if (line.startsWith("#")) {
                    inFields = line.equals(FIELDS);
                } else if (inFields) {
                    var item = FIELD.matcher(line);
                    if (item.matches()) {
                        key = item.group(1);
                        if (fields.put(key, item.group(2).strip()) != null) {
                            throw new IllegalStateException(key + " is in the guide's Fields lists twice");
                        }
                    } else if (!line.isBlank() && key != null) {
                        fields.merge(key, line.strip(), (text, more) -> text + " " + more);
                    }
                }
            }
        }
        return fields;
    }

    @Override
    public String markdown(GuideSection section) {
        return markdown(section, figures::value);
    }

    @Override
    public String markdown(GuideSection section, Year year) {
        return markdown(section, (file, path) -> figures.value(file, path, year));
    }

    private String markdown(GuideSection section, BiFunction<String, String, BigDecimal> figure) {
        var kept = new StringBuilder();
        boolean page = false;
        for (var line : Maps.getRequired(current().loaded(), section).body().split("\n", -1)) {
            var fence = line.strip();
            // An api block's text is kept, its fence not; a page block's dropped whole.
            if (fence.equals("::: page")) {
                page = true;
            } else if (fence.equals(":::")) {
                page = false;
            } else if (!page && !fence.equals("::: api")) {
                kept.append(line).append('\n');
            }
        }
        var text = new StringBuilder();
        var rest = kept.toString();
        int from = 0;
        while (from < rest.length()) {
            int brace = rest.indexOf('{', from);
            if (brace < 0) {
                break;
            }
            var match = GuideTag.parse(rest, brace);
            if (match.isEmpty() || (rest.charAt(Math.max(brace - 1, 0)) == '\\' && brace > 0)) {
                text.append(rest, from, brace + 1);
                from = brace + 1;
            } else {
                text.append(rest, from, brace)
                        .append(markdown(
                                match.get().tag(),
                                rest.substring(brace, match.get().end()),
                                figure));
                from = match.get().end();
            }
        }
        text.append(rest, from, rest.length());
        return "# " + section.title() + "\n\n"
                + SECTION_LINK
                        .matcher(text)
                        .replaceAll(link -> "](" + Guide.SCHEME + link.group(1) + "/" + link.group(2)
                                + (link.group(3) == null ? "" : link.group(3)) + ")");
    }

    private static String markdown(GuideTag tag, String written, BiFunction<String, String, BigDecimal> figure) {
        return switch (tag) {
            case GuideTag.Reference reference -> reference.show(figure.apply(reference.file(), reference.path()));
            case GuideTag.Literal literal -> literal.text();
            case GuideTag.Icon icon -> icon.name().equals("bi-question-circle") ? "(?)" : icon.name();
            case GuideTag.Anchor _ -> written;
        };
    }

    @Override
    public String html(GuideSection section) {
        var entry = Maps.getRequired(current().loaded(), section);
        var rendered = "<h2 id=\"" + section.name() + "\">" + escape(section.title()) + "</h2>\n"
                + html.render(entry.document());
        var scopeHtml = entry.scopeHtml();
        return scopeHtml == null ? rendered : rendered + "\n" + scopeHtml;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
