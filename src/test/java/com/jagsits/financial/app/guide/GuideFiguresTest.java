package com.jagsits.financial.app.guide;

import static java.util.stream.Collectors.groupingBy;

import com.jagsits.financial.common.validation.InvalidRequestException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

/**
 * The guide's sources hold their figures as tags that say where each comes from, resolve against the reference data,
 * keep every operation in one section and every link reaching an id, and render to Markdown with no HTML.
 */
@Tag("rules")
class GuideFiguresTest implements WithAssertions {

    private static final Path GUIDE = Path.of("src/main/resources/guide");
    private static final Path UI = Path.of("frontend/src");
    private static final Pattern FIGURE =
            Pattern.compile("\\$[0-9][0-9,]*(?:\\.[0-9]+)?|[0-9][0-9.,]*[⅓⅔]?%|[0-9]?[⅓⅔]%");
    private static final Pattern LINK = Pattern.compile("]\\((\\.\\./([a-z]+)/([a-z0-9-]+)\\.md)?(#[^)]*)?\\)");
    private static final Pattern PAGE_LINK =
            Pattern.compile("(?<![:\\w])(?:guide|help)=\"([a-z0-9-]+)\"|/help\\.html#([a-z0-9-]+)");
    private static final Pattern HTML = Pattern.compile("<[a-zA-Z/!]");

    private final DefaultResourceLoader loader = new DefaultResourceLoader();
    private final GuideBeanConfig config = new GuideBeanConfig();
    private final ReferenceFigures figures = config.referenceFigures(loader);
    private final Guide guide = config.guide(loader, figures);

    private record Source(String area, String name, String text) {}

    @Test
    void everyFigureSaysWhereItComesFrom() throws IOException {
        var unmarked = new ArrayList<String>();
        for (var source : sources()) {
            for (var line : withoutTags(source.text()).lines().toList()) {
                var figures = FIGURE.matcher(line);
                while (figures.find()) {
                    unmarked.add(source.name() + ": " + figures.group() + " in: " + line.strip());
                }
            }
        }
        assertThat(unmarked)
                .as("figures that are not a {ref}, {source} or {example}")
                .isEmpty();
    }

    @Test
    void eachReferencedFigureIsInTheReferenceData() throws IOException {
        int checked = 0;
        for (var source : sources()) {
            for (var tag : tags(source.text())) {
                if (tag instanceof GuideTag.Reference reference) {
                    checked++;
                    assertThat(figures.value(reference.file(), reference.path()))
                            .as(source.name() + ": " + reference)
                            .isNotNull();
                }
            }
        }
        assertThat(checked).as("figures checked").isPositive();
    }

    @Test
    void eachReferencedFigureIsInEveryYearItsFileHas() throws IOException {
        int checked = 0;
        for (var source : sources()) {
            for (var tag : tags(source.text())) {
                if (tag instanceof GuideTag.Reference reference) {
                    for (var year : figures.years(reference.file())) {
                        checked++;
                        assertThat(figures.value(reference.file(), reference.path(), year))
                                .as(source.name() + ": " + reference + " in " + year)
                                .isNotNull();
                    }
                }
            }
        }
        assertThat(checked).as("figures checked in a year").isPositive();
    }

    @Test
    void aYearTheFileDoesNotHaveIsTheLatestEarlierOneAndOneBeforeTheFirstIsRefused() {
        var file = "cpp/{year}.json";
        var years = new java.util.TreeSet<>(figures.years(file));
        var path = "ympe";

        assertThat(years).hasSizeGreaterThan(1);
        assertThat(figures.value(file, path, years.last().plusYears(5)))
                .isEqualTo(figures.value(file, path, years.last()))
                .isEqualTo(figures.value(file, path));
        assertThatThrownBy(() -> figures.value(file, path, years.first().minusYears(1)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must be " + years.first() + " or later");
    }

    @Test
    void eachSourceSaysWhereItIsFrom() throws IOException {
        for (var source : sources()) {
            for (var tag : tags(source.text())) {
                if (tag instanceof GuideTag.Literal literal && literal.kind() == GuideTag.Literal.Kind.SOURCE) {
                    assertThat(literal.label())
                            .as(source.name() + ": " + literal)
                            .isNotBlank();
                }
            }
        }
    }

    @Test
    void everyOperationIsInExactlyOneSection() throws IOException {
        var operations = Files.readAllLines(Path.of("src/main/resources/api/commands.tsv")).stream()
                .map(line -> line.split("\t", 2)[0])
                .toList();
        var documenting = guide.sections().stream()
                .flatMap(section -> section.operations().stream())
                .collect(groupingBy(operation -> operation));
        assertThat(documenting.keySet()).containsExactlyInAnyOrderElementsOf(operations);
        assertThat(documenting.values())
                .allSatisfy(sections -> assertThat(sections).hasSize(1));
    }

    @Test
    void everyLinkReachesAnId() throws IOException {
        var ids = new HashSet<String>();
        var idsOf = new java.util.HashMap<String, List<String>>();
        for (var source : sources()) {
            var own = new ArrayList<>(List.of(source.name()));
            tags(source.text()).stream()
                    .filter(GuideTag.Anchor.class::isInstance)
                    .map(tag -> ((GuideTag.Anchor) tag).id())
                    .forEach(own::add);
            idsOf.put(source.area() + "/" + source.name(), own);
            own.forEach(
                    id -> assertThat(ids.add(id)).as("id " + id + " is unique").isTrue());
        }
        var broken = new ArrayList<String>();
        for (var source : sources()) {
            var links = LINK.matcher(source.text());
            while (links.find()) {
                var target = links.group(1) == null
                        ? source.area() + "/" + source.name()
                        : links.group(2) + "/" + links.group(3);
                var fragment = links.group(4) == null ? null : links.group(4).substring(1);
                var reached = idsOf.get(target);
                if (reached == null || (fragment != null && !reached.contains(fragment))) {
                    broken.add(source.name() + ": " + links.group());
                }
            }
        }
        try (Stream<Path> pages = Files.walk(UI)) {
            for (var page :
                    pages.filter(p -> p.toString().matches(".*\\.(vue|ts)")).toList()) {
                var links = PAGE_LINK.matcher(Files.readString(page));
                while (links.find()) {
                    var id = links.group(1) != null ? links.group(1) : links.group(2);
                    if (!ids.contains(id)) {
                        broken.add(UI.relativize(page) + ": " + id);
                    }
                }
            }
        }
        assertThat(broken).as("links that reach no id").isEmpty();
    }

    @Test
    void theRenderedMarkdownHoldsNoHtml() {
        for (var section : guide.sections()) {
            var markdown = guide.markdown(section)
                    .replaceAll("(?s)```.*?```", "")
                    .replaceAll("`[^`]*`", "")
                    .replace("\\<", "");
            assertThat(HTML.matcher(markdown).find()).as(section.name()).isFalse();
        }
    }

    private List<Source> sources() throws IOException {
        try (Stream<Path> files = Files.walk(GUIDE)) {
            return files.filter(file -> file.toString().endsWith(".md"))
                    .map(file -> new Source(
                            file.getParent().getFileName().toString(),
                            file.getFileName().toString().replace(".md", ""),
                            read(file)))
                    .toList();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String withoutTags(String text) {
        var kept = new StringBuilder();
        int from = 0;
        for (int brace = text.indexOf('{'); brace >= 0; brace = text.indexOf('{', from)) {
            var match = GuideTag.parse(text, brace);
            kept.append(text, from, brace);
            from = match.map(GuideTag.Match::end).orElse(brace + 1);
            if (match.isEmpty()) {
                kept.append('{');
            }
        }
        return kept.append(text.substring(from)).toString();
    }

    private static List<GuideTag> tags(String text) {
        var tags = new ArrayList<GuideTag>();
        int from;
        for (int brace = text.indexOf('{'); brace >= 0; brace = text.indexOf('{', from)) {
            var match = GuideTag.parse(text, brace);
            from = match.map(GuideTag.Match::end).orElse(brace + 1);
            match.ifPresent(found -> tags.add(found.tag()));
        }
        return tags;
    }

    @Test
    void theSectionsAreTheFilesAndTheirAreasAreKnown() throws IOException {
        Map<String, Long> byArea =
                sources().stream().collect(groupingBy(Source::area, java.util.stream.Collectors.counting()));
        assertThat(guide.sections()).hasSize(sources().size());
        assertThat(guide.areas()).extracting(Guide.Area::name).containsExactlyInAnyOrderElementsOf(byArea.keySet());
    }
}
