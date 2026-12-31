package com.jagsits.financial.app.mcp;

import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.app.guide.GuideSection;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceTemplateSpecification;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.Resource;
import io.modelcontextprotocol.spec.McpSchema.ResourceTemplate;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import io.modelcontextprotocol.util.DefaultMcpUriTemplateManager;
import java.time.DateTimeException;
import java.time.Year;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultGuideResources implements GuideResources {

    private static final String MARKDOWN = "text/markdown";
    private static final String YEAR_TEMPLATE = Guide.SCHEME + "{area}/{section}?year={year}";

    private final Guide guide;

    @Override
    public List<SyncResourceSpecification> specifications() {
        return Stream.concat(Stream.of(list()), guide.sections().stream().map(this::section))
                .toList();
    }

    @Override
    public List<SyncResourceTemplateSpecification> templates() {
        var template = ResourceTemplate.builder(YEAR_TEMPLATE, "guide-year")
                .description("A section of the guide with the reference figures of a year (the latest earlier one the"
                        + " reference data has; a year before its first is an error), as guide://<area>/<section>"
                        + " is with the latest's")
                .mimeType(MARKDOWN)
                .build();
        var variables = new DefaultMcpUriTemplateManager(YEAR_TEMPLATE);
        return List.of(new SyncResourceTemplateSpecification(template, (_, request) -> {
            var values = variables.extractVariableValues(request.uri());
            var area = values.get("area");
            var sectionName = values.get("section");
            var yearText = values.get("year");
            if (area == null || area.isBlank() || sectionName == null || sectionName.isBlank()) {
                throw new IllegalArgumentException("No such section: " + request.uri());
            }
            if (yearText == null || yearText.isBlank()) {
                throw new InvalidRequestException(List.of(ValidationError.of("year", "must be a year, as 2026")));
            }
            var section = guide.section(area, sectionName)
                    .orElseThrow(() -> new IllegalArgumentException("No such section: " + request.uri()));
            return result(request.uri(), guide.markdown(section, year(yearText)));
        }));
    }

    private static Year year(String text) {
        try {
            return Year.of(Integer.parseInt(text));
        } catch (NumberFormatException | DateTimeException e) {
            throw new InvalidRequestException(List.of(ValidationError.of("year", "must be a year, as 2026")));
        }
    }

    private SyncResourceSpecification list() {
        var resource = Resource.builder(Guide.SCHEME, "guide")
                .description("The guide's sections: what each input means and how the engine uses it, by area")
                .mimeType(MARKDOWN)
                .build();
        return specification(
                resource,
                () -> guide.areas().stream()
                        .map(area -> "## " + area.title() + "\n\n"
                                + guide.sections().stream()
                                        .filter(section -> section.area().equals(area.name()))
                                        .map(section -> "- " + Guide.uri(section) + ": " + section.title())
                                        .collect(Collectors.joining("\n")))
                        .collect(Collectors.joining("\n\n", "# The guide\n\n", "\n")));
    }

    private SyncResourceSpecification section(GuideSection section) {
        var resource = Resource.builder(Guide.uri(section), section.area() + "/" + section.name())
                .description(section.title())
                .mimeType(MARKDOWN)
                .build();
        return specification(resource, () -> guide.markdown(section));
    }

    private static SyncResourceSpecification specification(
            Resource resource, java.util.function.Supplier<String> text) {
        return new SyncResourceSpecification(resource, (_, _) -> result(resource.uri(), text.get()));
    }

    private static ReadResourceResult result(String uri, String text) {
        return ReadResourceResult.builder(List.of(TextResourceContents.builder(uri, text)
                        .mimeType(MARKDOWN)
                        .build()))
                .build();
    }
}
