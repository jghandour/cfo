package com.jagsits.financial.app.guide;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

@RequiredArgsConstructor
final class DefaultReferenceFigures implements ReferenceFigures {

    private static final String YEAR = "{year}";
    private static final Pattern INDEX = Pattern.compile("\\[([0-9]+)]");

    /** The files under reference/ a path pattern matches, each's location and text. */
    private final Function<String, Map<String, String>> files;

    private final Cache<String, NavigableMap<Year, JsonNode>> filesCache =
            Caffeine.newBuilder().maximumSize(256).build();

    @Override
    public BigDecimal value(String file, String path) {
        return value(read(file).lastEntry().getValue(), file, path);
    }

    @Override
    public BigDecimal value(String file, String path, Year year) {
        var years = read(file);
        if (!file.contains(YEAR)) {
            return value(years.lastEntry().getValue(), file, path);
        }
        var floor = years.floorEntry(year);
        if (floor == null) {
            throw new InvalidRequestException(List.of(ValidationError.of(
                    "year", "must be " + years.firstKey() + " or later: no earlier year's figures are stored")));
        }
        return value(floor.getValue(), file, path);
    }

    @Override
    public Set<Year> years(String file) {
        return file.contains(YEAR) ? read(file).keySet() : Set.of();
    }

    private static BigDecimal value(JsonNode root, String file, String path) {
        var node = root;
        for (var part : path.split("\\.", 0)) {
            var name = INDEX.matcher(part).replaceAll("");
            if (!name.isEmpty()) {
                node = required(node.get(name), file, path);
            }
            var index = INDEX.matcher(part);
            while (index.find()) {
                node = required(node.get(Integer.parseInt(index.group(1))), file, path);
            }
        }
        // A rate the Act gives as a fraction is kept as one (docs/code.md): its value.
        if (node.has("numerator")) {
            return node.get("numerator")
                    .decimalValue()
                    .divide(node.get("denominator").decimalValue(), MathContext.DECIMAL64);
        }
        return node.decimalValue();
    }

    private static JsonNode required(@Nullable JsonNode node, String file, String path) {
        if (node == null) {
            throw new IllegalStateException("No " + path + " in reference/" + file);
        }
        return node;
    }

    /** Each year's file by its year; a file without {@code {year}} is one entry. */
    private NavigableMap<Year, JsonNode> read(String file) {
        return requireNonNull(filesCache.get(file, this::load));
    }

    private NavigableMap<Year, JsonNode> load(String file) {
        var years = file.contains(YEAR);
        var found = files.apply(years ? file.replace(YEAR, "{year:[0-9]{4}}") : file);
        if (found.isEmpty() || (!years && found.size() != 1)) {
            throw new IllegalStateException("Expected reference/" + file + ", found " + found.size());
        }
        var year = Pattern.compile(Pattern.quote(file).replace(YEAR, "\\E(\\d{4})\\Q") + "$");
        var byYear = new TreeMap<Year, JsonNode>();
        found.forEach((url, text) -> byYear.put(yearOf(year, url), Json.mapper().readTree(text)));
        return byYear;
    }

    private static Year yearOf(Pattern year, String url) {
        var matcher = year.matcher(url);
        return matcher.find() && matcher.groupCount() > 0 ? Year.of(Integer.parseInt(matcher.group(1))) : Year.of(0);
    }
}
