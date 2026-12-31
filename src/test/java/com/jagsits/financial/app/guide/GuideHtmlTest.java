package com.jagsits.financial.app.guide;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.assertj.core.api.WithAssertions;
import org.commonmark.node.Heading;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("rules")
class GuideHtmlTest implements WithAssertions {

    private static final Path GUIDE_DIR = Path.of("src/main/resources/guide");

    /** {@link GuideHtml#parse(String)} never resolves reference figures. */
    private static final GuideHtml GUIDE_HTML = new GuideHtml(new ReferenceFigures() {
        @Override
        public BigDecimal value(String file, String path) {
            throw new UnsupportedOperationException();
        }

        @Override
        public BigDecimal value(String file, String path, Year year) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<Year> years(String file) {
            return Set.of();
        }
    });

    @Test
    void crossSectionLinksPreserveBothSectionAndAnchor() {
        assertThat(GuideHtml.href("../personal/personal-tax.md")).isEqualTo("/guide#personal-tax");
        assertThat(GuideHtml.href("../personal/personal-tax.md#")).isEqualTo("../personal/personal-tax.md#");
        assertThat(GuideHtml.href("../personal/personal-tax.md#marginal-rate"))
                .isEqualTo("/guide#personal-tax#marginal-rate");
        assertThat(GuideHtml.href("#local-term")).isEqualTo("#local-term");
        assertThat(GuideHtml.href("https://example.com")).isEqualTo("https://example.com");
    }

    @Test
    void everyInternalGuideLinkResolvesToARealSectionAndAnchor() throws IOException {
        assertThat(Files.isDirectory(GUIDE_DIR))
                .as("src/main/resources/guide/ directory must exist")
                .isTrue();
        var documents = new LinkedHashMap<String, Node>();
        var anchorsBySection = new LinkedHashMap<String, Set<String>>();
        try (var files = Files.walk(GUIDE_DIR)) {
            for (var file :
                    files.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                var fileName = file.getFileName().toString();
                if (fileName.equalsIgnoreCase("README.md")) {
                    continue;
                }
                var relative = GUIDE_DIR.relativize(file);
                var parent = relative.getParent();
                var area = parent == null ? "" : parent.toString().replace('\\', '/');
                var slug = fileName.substring(0, fileName.length() - ".md".length());
                var key = area.isEmpty() ? slug : area + "/" + slug;
                var document = GUIDE_HTML.parse(Files.readString(file));
                documents.put(key, document);
                anchorsBySection.put(key, collectAnchors(slug, document));
            }
        }
        assertThat(documents).as("guide markdown files").isNotEmpty();

        var problems = validateInternalLinks(documents, anchorsBySection);
        assertThat(problems).as("broken or malformed internal guide links").isEmpty();
    }

    @Test
    void stripFieldsRemovesApiFieldsSectionFromHtml() {
        var withFollowing = GUIDE_HTML.parse("""
                ---
                title: "TFSA"
                order: 1
                ---

                Plain explanation.

                ## Fields

                - `TfsaRequest.year`: the year.

                ### Nested

                Details.

                ## After

                Kept.
                """);
        GuideHtml.stripFields(withFollowing);
        assertThat(GUIDE_HTML.render(withFollowing))
                .contains("Plain explanation.")
                .contains("<h2>After</h2>")
                .contains("Kept.")
                .doesNotContain("Fields")
                .doesNotContain("TfsaRequest.year")
                .doesNotContain("Nested");

        var toEof = GUIDE_HTML.parse("""
                ---
                title: "TFSA"
                order: 1
                ---

                Plain explanation.

                ## Fields {#fields}

                - `TfsaRequest.year`: the year.
                """);
        GuideHtml.stripFields(toEof);
        assertThat(GUIDE_HTML.render(toEof))
                .contains("Plain explanation.")
                .doesNotContain("Fields")
                .doesNotContain("TfsaRequest.year");
    }

    @Test
    void hasPageContentIsFalseForApiOnlySections() {
        var apiOnly = GUIDE_HTML.parse("""
                ---
                title: "CLI"
                order: 1
                ---

                ::: api

                Shell usage.

                :::

                ## Fields

                - `CliRequest.flag`: a flag.
                """);
        GuideHtml.stripFields(apiOnly);
        var shared = GUIDE_HTML.parse("""
                ---
                title: "Shared"
                order: 2
                ---

                Visible text.
                """);
        assertThat(GuideHtml.hasPageContent(apiOnly)).isFalse();
        assertThat(GuideHtml.hasPageContent(shared)).isTrue();
    }

    @Test
    void noWebGuideSectionContainsDeadRepositoryPaths() throws IOException {
        var badPaths = List.of(
                "docs/model/",
                "docs/designs/",
                "docs/roadmap.md",
                "docs/api.md",
                "docs/code.md",
                "src/main/resources/");
        var dummyFiguresHtml = new GuideHtml(new ReferenceFigures() {
            @Override
            public BigDecimal value(String file, String path) {
                return BigDecimal.ONE;
            }

            @Override
            public BigDecimal value(String file, String path, Year year) {
                return BigDecimal.ONE;
            }

            @Override
            public Set<Year> years(String file) {
                return Set.of();
            }
        });
        var violations = new ArrayList<String>();
        try (var files = Files.walk(GUIDE_DIR)) {
            for (var file :
                    files.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                if (file.getFileName().toString().equalsIgnoreCase("README.md")) {
                    continue;
                }
                var doc = dummyFiguresHtml.parse(Files.readString(file));
                GuideHtml.stripFields(doc);
                if (!GuideHtml.hasPageContent(doc)) {
                    continue;
                }
                var rendered = dummyFiguresHtml.render(doc);
                for (var bad : badPaths) {
                    if (rendered.contains(bad)) {
                        violations.add(GUIDE_DIR.relativize(file) + " renders " + bad);
                    }
                }
            }
        }
        var scopeDir = Path.of("src/main/resources/scope");
        try (var files = Files.list(scopeDir)) {
            for (var file :
                    files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                var root = Json.mapper().readTree(Files.readString(file));
                for (var entry : root.path("entries")) {
                    var id = entry.path("id").asString("");
                    var text = entry.path("behavior").asString("") + " "
                            + entry.path("reason").asString("");
                    for (var bad : badPaths) {
                        if (text.contains(bad)) {
                            violations.add(file.getFileName() + "#" + id + " references " + bad);
                        }
                    }
                }
            }
        }
        assertThat(violations)
                .as("web guide sections with repository-only paths")
                .isEmpty();
    }

    @Test
    void internalLinkValidationCatchesBrokenAndMalformedLinks() {
        var targetMd = """
                ---
                title: "Personal tax"
                order: 1
                ---

                ### Marginal rate {#marginal-rate}

                Not a heading {#ignored-anchor}.
                """;
        var sourceMd = """
                ---
                title: "Source"
                order: 2
                ---

                ### Local term {#local-term}

                Valid: [tax](../personal/personal-tax.md), [rate](../personal/personal-tax.md#marginal-rate),
                [local](#local-term), [external](https://example.com).

                Broken: [missing section](../personal/no-such-section.md),
                [wrong area](../corporate/personal-tax.md),
                [missing anchor](../personal/personal-tax.md#no-such-anchor),
                [non-heading anchor](../personal/personal-tax.md#ignored-anchor),
                [empty anchor](../personal/personal-tax.md#),
                [sibling](./personal-tax.md),
                [escaped](../../docs/roadmap.md),
                [bad local](#missing-local),
                [empty local](#).
                """;
        var targetDoc = GUIDE_HTML.parse(targetMd);
        var sourceDoc = GUIDE_HTML.parse(sourceMd);
        var documents = new LinkedHashMap<String, Node>();
        documents.put("personal/personal-tax", targetDoc);
        documents.put("planning/source", sourceDoc);
        var anchorsBySection = new LinkedHashMap<String, Set<String>>();
        anchorsBySection.put("personal/personal-tax", collectAnchors("personal-tax", targetDoc));
        anchorsBySection.put("planning/source", collectAnchors("source", sourceDoc));

        var problems = validateInternalLinks(documents, anchorsBySection);
        assertThat(problems).hasSize(9);
        assertThat(problems).anyMatch(p -> p.contains("personal/no-such-section"));
        assertThat(problems).anyMatch(p -> p.contains("corporate/personal-tax"));
        assertThat(problems).anyMatch(p -> p.contains("#no-such-anchor"));
        assertThat(problems).anyMatch(p -> p.contains("#ignored-anchor"));
        assertThat(problems).anyMatch(p -> p.contains("../personal/personal-tax.md#") && p.contains("malformed"));
        assertThat(problems).anyMatch(p -> p.contains("./personal-tax.md") && p.contains("malformed"));
        assertThat(problems).anyMatch(p -> p.contains("../../docs/roadmap.md") && p.contains("malformed"));
        assertThat(problems).anyMatch(p -> p.contains("#missing-local"));
        assertThat(problems).anyMatch(p -> p.contains("\"#\""));
    }

    private static Set<String> collectAnchors(String slug, Node document) {
        var anchors = new LinkedHashSet<String>();
        anchors.add(slug);
        walk(document, node -> {
            if (node instanceof Heading heading) {
                for (Node child = heading.getFirstChild(); child != null; child = child.getNext()) {
                    if (child instanceof TagNode tag && tag.getTag() instanceof GuideTag.Anchor(String id)) {
                        anchors.add(id);
                    }
                }
            }
        });
        return anchors;
    }

    private static List<String> validateInternalLinks(
            Map<String, Node> documents, Map<String, Set<String>> anchorsBySection) {
        var problems = new ArrayList<String>();
        documents.forEach((sourceKey, document) -> {
            var ownAnchors = anchorsBySection.getOrDefault(sourceKey, Set.of());
            walk(document, node -> {
                if (node instanceof Link link) {
                    checkLink(sourceKey, link.getDestination(), ownAnchors, anchorsBySection, problems);
                }
            });
        });
        return problems;
    }

    private static void checkLink(
            String sourceKey,
            String destination,
            Set<String> ownAnchors,
            Map<String, Set<String>> anchorsBySection,
            List<String> problems) {
        if (destination.startsWith("http://") || destination.startsWith("https://")) {
            return;
        }
        if (destination.startsWith("#")) {
            var anchor = destination.substring(1);
            if (anchor.isEmpty() || !ownAnchors.contains(anchor)) {
                problems.add(sourceKey + ": broken same-section anchor \"" + destination + "\"");
            }
            return;
        }
        var sectionLink = GuideHtml.SECTION_LINK.matcher(destination);
        if (sectionLink.matches()) {
            var area = destination.substring("../".length(), destination.indexOf('/', "../".length()));
            var section = sectionLink.group(1);
            var anchor = sectionLink.group(2);
            var targetKey = area + "/" + section;
            var targetAnchors = anchorsBySection.get(targetKey);
            if (targetAnchors == null) {
                problems.add(
                        sourceKey + ": unknown target section \"" + targetKey + "\" in link \"" + destination + "\"");
            } else if (anchor != null && !targetAnchors.contains(anchor)) {
                problems.add(sourceKey + ": unknown anchor \"#" + anchor + "\" in section \"" + targetKey
                        + "\" (link \"" + destination + "\")");
            }
            return;
        }
        if (destination.startsWith("../")
                || destination.startsWith("./")
                || destination.startsWith("/guide")
                || destination.endsWith(".md")
                || destination.contains(".md#")) {
            problems.add(sourceKey + ": malformed cross-section link \"" + destination
                    + "\" (must match ../<area>/<section>.md[#<anchor>])");
        }
    }

    private static void walk(Node node, Consumer<Node> action) {
        action.accept(node);
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            walk(child, action);
        }
    }
}
