package com.jagsits.financial.app.guide;

import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;

/** The guide: Markdown files, one a section, read once at start and rendered for each reader. */
public interface Guide {

    String SCHEME = "guide://";

    static String uri(GuideSection section) {
        return SCHEME + section.area() + "/" + section.name();
    }

    /** By area, then order. */
    List<GuideSection> sections();

    /** Sections with web-page content (non-API blocks or structured Scope entries), by area and order. */
    List<GuideSection> pageSections();

    /** The areas in the order the guide reads. */
    List<Area> areas();

    Optional<GuideSection> section(String area, String name);

    /** The section documenting an operation (its operationId). */
    Optional<GuideSection> documenting(String operationId);

    /**
     * Each section's closing {@code ## Fields} list (docs/api.md, The OpenAPI spec): the text of each request property
     * by {@code <Schema>.<property>}, as the spec names it, figures filled in. A property is in one section only.
     */
    Map<String, String> fields();

    /** For a model or a terminal: the {@code api} blocks kept, the {@code page} ones dropped, figures filled in. */
    String markdown(GuideSection section);

    /**
     * The same with the figures of a year (the latest earlier one the reference data has, for a file with a year).
     *
     * @throws com.jagsits.financial.common.validation.InvalidRequestException when the year is before a figure's first
     */
    String markdown(GuideSection section, Year year);

    /**
     * For the pages: the {@code page} blocks kept, the {@code api} blocks and {@code ## Fields} omitted, structured
     * Scope collapsed, and figures filled in.
     */
    String html(GuideSection section);

    @Builder(toBuilder = true)
    record Area(String name, String title) {}
}
