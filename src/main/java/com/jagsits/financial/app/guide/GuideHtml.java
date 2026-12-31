package com.jagsits.financial.app.guide;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.commonmark.ext.front.matter.YamlFrontMatterBlock;
import org.commonmark.ext.front.matter.YamlFrontMatterExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.Heading;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlRenderer;

/** The guide's Markdown to HTML for the pages: the {@code page} blocks, each tag as its text, links to the page's. */
final class GuideHtml {

    static final String PAGE = "/guide#";
    static final Pattern SECTION_LINK = Pattern.compile("^\\.\\./[a-z]+/([a-z0-9-]+)\\.md(?:#(.+))?$");

    private final Parser parser = Parser.builder()
            .extensions(List.of(TablesExtension.create(), YamlFrontMatterExtension.create()))
            .customBlockParserFactory(new AudienceBlockParser.Factory())
            .customInlineContentParserFactory(new TagInlineParser.Factory())
            .build();

    private final HtmlRenderer renderer;

    GuideHtml(ReferenceFigures figures) {
        renderer = HtmlRenderer.builder()
                .extensions(List.of(TablesExtension.create()))
                .escapeHtml(true)
                .sanitizeUrls(true)
                .nodeRendererFactory(context -> new Renderer(context, figures))
                .attributeProviderFactory(_ -> (node, _, attributes) -> {
                    if (node instanceof Link link) {
                        attributes.put("href", href(link.getDestination()));
                        attributes.remove("rel");
                    }
                })
                .build();
    }

    Node parse(String markdown) {
        return parser.parse(markdown);
    }

    /**
     * Removes any {@code ## Fields} section (from the heading through the node before the next level-1 or level-2
     * heading) so API schema property lists are omitted from web HTML while remaining in Markdown for OpenAPI, MCP,
     * and the CLI.
     */
    static void stripFields(Node document) {
        boolean skipping = false;
        for (Node child = document.getFirstChild(); child != null; ) {
            Node next = child.getNext();
            if (child instanceof Heading heading && heading.getLevel() <= 2) {
                skipping = heading.getLevel() == 2 && headingText(heading).equals("Fields");
            }
            if (skipping) {
                child.unlink();
            }
            child = next;
        }
    }

    private static String headingText(Heading heading) {
        var text = new StringBuilder();
        for (Node child = heading.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Text literal) {
                text.append(literal.getLiteral());
            }
        }
        return text.toString().strip();
    }

    /**
     * True when the document has at least one top-level block visible on web pages (excluding YAML front matter and
     * {@code ::: api} blocks).
     */
    static boolean hasPageContent(Node document) {
        for (Node child = document.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof YamlFrontMatterBlock) {
                continue;
            }
            if (child instanceof AudienceBlock block && block.getAudience() == AudienceBlock.Audience.API) {
                continue;
            }
            return true;
        }
        return false;
    }

    String render(Node document) {
        return renderer.render(document);
    }

    /** Renders a single paragraph of inline Markdown (e.g. code spans) to escaped HTML without wrapping {@code <p>}. */
    String renderInline(String markdown) {
        var rendered = renderer.render(parser.parse(markdown)).strip();
        if (rendered.startsWith("<p>") && rendered.endsWith("</p>")) {
            return rendered.substring("<p>".length(), rendered.length() - "</p>".length());
        }
        return rendered;
    }

    /** A link to another section is to `/guide#<section>` (or `/guide#<section>#<anchor>` when it names an anchor). */
    static String href(String destination) {
        var section = SECTION_LINK.matcher(destination);
        if (!section.matches()) {
            return destination;
        }
        return PAGE + section.group(1) + (section.group(2) != null ? "#" + section.group(2) : "");
    }

    @RequiredArgsConstructor
    private static final class Renderer implements NodeRenderer {

        private final HtmlNodeRendererContext context;
        private final ReferenceFigures figures;

        @Override
        public Set<Class<? extends Node>> getNodeTypes() {
            return Set.of(TagNode.class, AudienceBlock.class, Heading.class);
        }

        @Override
        public void render(Node node) {
            switch (node) {
                case TagNode tag -> tag(tag.getTag());
                case AudienceBlock block -> {
                    if (block.getAudience() == AudienceBlock.Audience.PAGE) {
                        children(block);
                    }
                }
                case Heading heading -> heading(heading);
                default -> throw new IllegalStateException("Not rendered: " + node);
            }
        }

        private void tag(GuideTag tag) {
            var writer = context.getWriter();
            switch (tag) {
                case GuideTag.Reference reference ->
                    writer.text(reference.show(figures.value(reference.file(), reference.path())));
                case GuideTag.Literal literal -> writer.text(literal.text());
                case GuideTag.Icon icon -> {
                    String glyph = icon.name().equals("bi-question-circle") ? "help" : icon.name();
                    writer.tag("span", Map.of("class", "material-symbols-outlined", "aria-hidden", "true"));
                    writer.text(glyph);
                    writer.tag("/span");
                }
                case GuideTag.Anchor _ -> {}
            }
        }

        private void heading(Heading heading) {
            var name = "h" + heading.getLevel();
            var attributes = new LinkedHashMap<String, String>();
            for (Node child = heading.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof TagNode tag && tag.getTag() instanceof GuideTag.Anchor(String id)) {
                    attributes.put("id", id);
                }
            }
            var writer = context.getWriter();
            writer.line();
            writer.tag(name, context.extendAttributes(heading, name, attributes));
            for (Node child = heading.getFirstChild(); child != null; child = child.getNext()) {
                if (!(child instanceof TagNode tag && tag.getTag() instanceof GuideTag.Anchor)) {
                    context.render(child);
                }
            }
            writer.tag("/" + name);
            writer.line();
        }

        private void children(Node parent) {
            for (Node child = parent.getFirstChild(); child != null; child = child.getNext()) {
                context.render(child);
            }
        }
    }
}
