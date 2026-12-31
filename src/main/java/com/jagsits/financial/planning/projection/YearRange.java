package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.Year;
import java.util.List;
import java.util.regex.Pattern;
import lombok.Builder;

/**
 * The years a projection's response gives (the endpoint's {@code ?years=}, the MCP tool's {@code years}): {@code all},
 * {@code none}, a year ({@code 2040}) or the years from one to another ({@code 2040-2045}). None is the empty range.
 */
@Builder(toBuilder = true)
public record YearRange(Year first, Year last) {

    public static final YearRange ALL = YearRange.builder()
            .first(Year.of(Year.MIN_VALUE))
            .last(Year.of(Year.MAX_VALUE))
            .build();
    public static final YearRange NONE = YearRange.builder()
            .first(Year.of(Year.MAX_VALUE))
            .last(Year.of(Year.MIN_VALUE))
            .build();
    private static final Pattern RANGE = Pattern.compile("(\\d{4})(?:-(\\d{4}))?");

    public YearRange {
        requireNonNull(first);
        requireNonNull(last);
    }

    /**
     * The years the text names.
     *
     * @throws InvalidRequestException under {@code field} if the text is none of the forms, or its first year is after
     *     its last
     */
    public static YearRange parse(String text, String field) {
        if (text.equals("all")) {
            return ALL;
        }
        if (text.equals("none")) {
            return NONE;
        }
        var matcher = RANGE.matcher(text);
        if (!matcher.matches()) {
            throw invalid(field, "must be all, none, a year or a range of years (2040-2045)");
        }
        var first = Year.parse(matcher.group(1));
        var last = matcher.group(2) == null ? first : Year.parse(matcher.group(2));
        if (first.isAfter(last)) {
            throw invalid(field, "must not end before it starts");
        }
        return YearRange.builder().first(first).last(last).build();
    }

    boolean includes(Year year) {
        return !year.isBefore(first) && !year.isAfter(last);
    }

    private static InvalidRequestException invalid(String field, String message) {
        return new InvalidRequestException(List.of(ValidationError.of(field, message)));
    }
}
