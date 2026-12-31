package com.jagsits.financial.app.guide;

import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The guide for the pages (HTML) and for a model or a terminal (Markdown). */
@RestController
@RequiredArgsConstructor
class GuideController {

    private static final MediaType MARKDOWN = MediaType.parseMediaType("text/markdown;charset=UTF-8");

    private final Guide guide;

    @Builder(toBuilder = true)
    record Areas(List<AreaSections> areas) {

        Areas {
            areas = List.copyOf(areas);
        }
    }

    @Builder(toBuilder = true)
    record AreaSections(String area, String title, List<Entry> sections) {

        AreaSections {
            sections = List.copyOf(sections);
        }
    }

    /**
     * @param operations the operationIds it documents
     */
    @Builder(toBuilder = true)
    record Entry(String name, String title, List<String> operations) {

        Entry {
            operations = List.copyOf(operations);
        }
    }

    @ApiResponse(
            responseCode = "200",
            description = "The guide's sections, by area and order",
            content = {
                @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Areas.class)),
                @Content(mediaType = MediaType.TEXT_PLAIN_VALUE, schema = @Schema(type = "string"))
            })
    @Operation(
            summary = "The guide's sections",
            description = "The guide's sections by area and order, each with its title and the operationIds it"
                    + " documents: format json (the default) or text (a line a section for a terminal: area/name,"
                    + " title and the operationIds, comma-separated, tab-separated). Audience all (the default) lists"
                    + " every section; page lists only sections with web-page content.")
    @GetMapping("/api/v1/guide")
    public ResponseEntity<Object> sections(
            @RequestParam(defaultValue = "json") String format, @RequestParam(defaultValue = "all") String audience) {
        var errors = new ArrayList<ValidationError>();
        if (!format.equals("json") && !format.equals("text")) {
            errors.add(ValidationError.of("format", "must be json or text"));
        }
        if (!audience.equals("all") && !audience.equals("page")) {
            errors.add(ValidationError.of("audience", "must be all or page"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        var listed = audience.equals("page") ? guide.pageSections() : guide.sections();
        return format.equals("text")
                ? ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(text(listed))
                : ResponseEntity.ok(areas(listed));
    }

    private String text(List<GuideSection> listed) {
        return listed.stream()
                .map(section -> section.area() + "/" + section.name() + "\t" + section.title() + "\t"
                        + String.join(",", section.operations()) + "\n")
                .collect(Collectors.joining());
    }

    private Areas areas(List<GuideSection> listed) {
        return Areas.builder()
                .areas(guide.areas().stream()
                        .map(area -> AreaSections.builder()
                                .area(area.name())
                                .title(area.title())
                                .sections(listed.stream()
                                        .filter(section -> section.area().equals(area.name()))
                                        .map(section -> Entry.builder()
                                                .name(section.name())
                                                .title(section.title())
                                                .operations(section.operations())
                                                .build())
                                        .toList())
                                .build())
                        .filter(area -> !area.sections().isEmpty())
                        .toList())
                .build();
    }

    @ApiResponse(responseCode = "200", description = "The section, as Markdown or HTML")
    @ApiResponse(responseCode = "404", description = "No such section", content = @Content)
    @Operation(
            summary = "A section of the guide",
            description = "One section, what each input means and how the engine uses it: format markdown (the"
                    + " default; for a model or a terminal) or html (for the pages). The year, for markdown,"
                    + " is the one whose reference figures it shows (the latest earlier one the reference data has"
                    + " for a figure's file; a year before the first it has is a 400), the latest when left out. 404"
                    + " when there is no such section.")
    @GetMapping(
            value = "/api/v1/guide/sections/{area}/{section}",
            produces = {"text/markdown;charset=UTF-8", MediaType.TEXT_HTML_VALUE})
    public ResponseEntity<String> section(
            @PathVariable String area,
            @PathVariable String section,
            @RequestParam(defaultValue = "markdown") String format,
            @RequestParam(required = false) @Nullable Year year) {
        if (!format.equals("markdown") && !format.equals("html")) {
            throw new InvalidRequestException(List.of(ValidationError.of("format", "must be markdown or html")));
        }
        return guide.section(area, section)
                .map(found -> format.equals("html")
                        ? ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(guide.html(found))
                        : ResponseEntity.ok()
                                .contentType(MARKDOWN)
                                .body(year == null ? guide.markdown(found) : guide.markdown(found, year)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
