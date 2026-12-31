package com.jagsits.financial.app.guide;

import static java.util.Objects.requireNonNull;

import java.util.List;
import lombok.Builder;

/**
 * One file of the guide, {@code guide/<area>/<name>.md}.
 *
 * @param name       its file's name, also the anchor the pages link to
 * @param operations the operationIds it documents
 */
@Builder(toBuilder = true)
public record GuideSection(String area, String name, String title, int order, List<String> operations) {

    public GuideSection {
        requireNonNull(area);
        requireNonNull(name);
        requireNonNull(title);
        operations = List.copyOf(operations);
    }
}
