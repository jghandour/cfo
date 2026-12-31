package com.jagsits.financial.app.guide;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Structured Scope entries loaded from {@code scope/<slug>.json} (docs/testing.md, Structural rules). Rendered as a
 * {@code ## Scope} section in Markdown (MCP and CLI) and as a collapsible {@code <details class="guide-scope">} block
 * in HTML (web help page) so both stay in step with the build's scope assertions.
 */
final class ScopeCatalog {

    /**
     * Planning's structured Scope file ({@code scope/planning.json}) uses slug {@code "planning"} rather than an
     * operationId; it renders on the {@code projections} guide section ({@code planning/assumptions}).
     */
    private static final Map<String, String> OPERATION_ALIASES = Map.of("projections", "planning");

    private final Map<String, List<Entry>> bySlug;

    @Builder(toBuilder = true)
    record Entry(
            String id,
            String status,
            String enforcement,
            @Nullable String roadmap,
            String behavior,
            String reason) {

        Entry {
            requireNonNull(id);
            requireNonNull(status);
            requireNonNull(enforcement);
            requireNonNull(behavior);
            requireNonNull(reason);
        }
    }

    private ScopeCatalog(Map<String, List<Entry>> bySlug) {
        this.bySlug = Map.copyOf(bySlug);
    }

    static ScopeCatalog empty() {
        return new ScopeCatalog(Map.of());
    }

    static ScopeCatalog load(Map<String, String> jsonByLocation) {
        if (jsonByLocation.isEmpty()) {
            return empty();
        }
        var parsed = new LinkedHashMap<String, List<Entry>>();
        for (var text : jsonByLocation.values()) {
            var root = Json.mapper().readTree(text);
            var slug = root.path("slug").asString("");
            if (slug.isBlank()) {
                continue;
            }
            var entries = new ArrayList<Entry>();
            for (var node : root.path("entries")) {
                entries.add(parseEntry(node));
            }
            parsed.put(slug, List.copyOf(entries));
        }
        return new ScopeCatalog(parsed);
    }

    private static Entry parseEntry(JsonNode node) {
        var roadmapNode = node.path("roadmap");
        String roadmap = roadmapNode.isString() ? roadmapNode.asString("") : null;
        return Entry.builder()
                .id(node.path("id").asString(""))
                .status(node.path("status").asString(""))
                .enforcement(node.path("enforcement").asString(""))
                .roadmap(roadmap != null && !roadmap.isBlank() ? roadmap : null)
                .behavior(node.path("behavior").asString(""))
                .reason(node.path("reason").asString(""))
                .build();
    }

    /**
     * Markdown {@code ## Scope} block for a guide section when any of its operations has migrated entries in
     * {@code scope/<slug>.json} (including {@code scope/planning.json} on {@code projections}); empty while the section
     * still points to prose Scope.
     */
    Optional<String> markdownFor(GuideSection section) {
        var entries = entriesFor(section);
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        var md = new StringBuilder("## Scope\n\n");
        for (var entry : entries) {
            var label = "DEFERRED".equals(entry.status()) ? "Deferred" : "Out of scope";
            md.append("- **")
                    .append(entry.id())
                    .append("** (")
                    .append(label)
                    .append("): ")
                    .append(entry.behavior());
            if (!entry.behavior().endsWith(".")) {
                md.append('.');
            }
            md.append(' ').append(entry.reason());
            if (entry.roadmap() != null) {
                md.append(" (Roadmap: ").append(entry.roadmap()).append(".)");
            }
            md.append('\n');
        }
        return Optional.of(md.toString());
    }

    /**
     * Collapsible HTML block for the web guide: plain-language descriptions rendered through inline Markdown (so code
     * spans render as {@code <code>} and HTML is escaped), without internal scope IDs or repository roadmap pointers.
     * Empty when no migrated entries apply to the section.
     */
    Optional<String> htmlFor(GuideSection section, UnaryOperator<String> renderInline) {
        var entries = entriesFor(section);
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        var html = new StringBuilder();
        html.append("<details class=\"guide-scope\">\n")
                .append("<summary>What's not covered (")
                .append(entries.size())
                .append(")</summary>\n")
                .append("<ul>\n");
        for (var entry : entries) {
            html.append("<li>");
            if ("DEFERRED".equals(entry.status())) {
                html.append("<em>Not yet supported:</em> ");
            }
            var behavior = entry.behavior().strip();
            var reason = entry.reason().strip();
            var combined =
                    reason.isEmpty() ? behavior : (behavior.endsWith(".") ? behavior : behavior + ".") + " " + reason;
            html.append(renderInline.apply(combined)).append("</li>\n");
        }
        html.append("</ul>\n</details>\n");
        return Optional.of(html.toString());
    }

    private List<Entry> entriesFor(GuideSection section) {
        var entries = new ArrayList<Entry>();
        for (var operation : section.operations()) {
            var found = bySlug.get(operation);
            if (found != null) {
                entries.addAll(found);
            }
            var aliased = OPERATION_ALIASES.get(operation);
            if (aliased != null) {
                var extra = bySlug.get(aliased);
                if (extra != null) {
                    entries.addAll(extra);
                }
            }
        }
        return entries;
    }
}
