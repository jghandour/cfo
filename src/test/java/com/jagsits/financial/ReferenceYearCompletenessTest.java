package com.jagsits.financial;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Every calculator's year-partitioned reference folder, history table, and future-amendment watch stay in step across
 * published years (docs/testing.md, Structural rules).
 */
@Tag("rules")
class ReferenceYearCompletenessTest implements WithAssertions {

    private static final Path REFERENCE = Path.of("src/main/resources/reference");
    private static final Path FUTURE_AMENDMENTS = Path.of("src/test/resources/rules/future-amendments.json");
    private static final Pattern YEAR_DIR = Pattern.compile("\\d{4}");
    private static final Pattern YEAR_FILE = Pattern.compile("(\\d{4})\\.json");

    /**
     * Every year-partitioned reference folder reaches the latest published year, but for the folders whose next year
     * isn't published or stored yet (docs/roadmap.md, Annual upkeep): a folder a year behind the others is named here
     * until its own year is in, so a year added to some folders and forgotten in another fails.
     */
    @Test
    void everyYearPartitionedReferenceFolderReachesTheLatestYear() throws IOException {
        var yearsByFolder = yearPartitionedFolders();
        assertThat(yearsByFolder).as("year-partitioned reference folders").isNotEmpty();

        var latestByFolder = new TreeMap<String, Year>();
        yearsByFolder.forEach((folder, years) -> latestByFolder.put(folder, years.last()));
        var latest =
                latestByFolder.values().stream().max(Comparator.naturalOrder()).orElseThrow();

        var behind = new TreeSet<String>();
        latestByFolder.forEach((folder, year) -> {
            if (year.isBefore(latest)) {
                behind.add(folder + ": latest year " + year + ", the others' " + latest);
            }
        });
        assertThat(behind)
                .as("year-partitioned reference folders behind the latest year")
                .isEmpty();
    }

    /**
     * Within each multi-jurisdiction year-partitioned folder ({@code benefits/child/<year>}, {@code tax/personal/<year>},
     * etc.), every year present carries the same jurisdiction JSON files.
     */
    @Test
    void multiJurisdictionYearFoldersHaveSameJurisdictionFiles() throws IOException {
        var problems = new ArrayList<String>();
        for (var entry : yearPartitionedFolders().entrySet()) {
            var folder = REFERENCE.resolve(entry.getKey());
            var filesByYear = new TreeMap<Year, Set<String>>();
            for (var year : entry.getValue()) {
                var yearDir = folder.resolve(year.toString());
                if (!Files.isDirectory(yearDir)) {
                    continue;
                }
                try (var files = Files.list(yearDir)) {
                    var names = new TreeSet<String>();
                    files.filter(f -> f.toString().endsWith(".json"))
                            .map(f -> f.getFileName().toString())
                            .forEach(names::add);
                    filesByYear.put(year, names);
                }
            }
            if (filesByYear.size() < 2) {
                continue;
            }
            var expected = filesByYear.lastEntry().getValue();
            for (var yearEntry : filesByYear.entrySet()) {
                if (!yearEntry.getValue().equals(expected)) {
                    problems.add(entry.getKey() + "/" + yearEntry.getKey() + ": " + yearEntry.getValue()
                            + " differs from " + expected);
                }
            }
        }
        assertThat(problems)
                .as("year folders with mismatched jurisdiction files")
                .isEmpty();
    }

    /**
     * {@code cpp/ympe-history.json}'s latest {@code ympe} and {@code yampe} years match {@code cpp}'s latest reference
     * year, and {@code registered/tfsa.json} and {@code registered/rrsp.json} reach at least it.
     */
    @Test
    void historyTablesAndRegisteredLimitsMatchPublishedYears() throws IOException {
        var yearsByFolder = yearPartitionedFolders();
        var cppLatest = yearsByFolder.get("cpp").last();

        var ympeRoot = Json.mapper().readTree(Files.readString(REFERENCE.resolve("cpp/ympe-history.json")));
        var maxYmpe = maxYearKey(ympeRoot.path("ympe"));
        var maxYampe = maxYearKey(ympeRoot.path("yampe"));
        assertThat(maxYmpe)
                .as("cpp/ympe-history.json ympe latest year must match cpp/<year>.json")
                .isEqualTo(cppLatest);
        assertThat(maxYampe)
                .as("cpp/ympe-history.json yampe latest year must match cpp/<year>.json")
                .isEqualTo(cppLatest);

        var tfsaRoot = Json.mapper().readTree(Files.readString(REFERENCE.resolve("registered/tfsa.json")));
        var rrspRoot = Json.mapper().readTree(Files.readString(REFERENCE.resolve("registered/rrsp.json")));
        assertThat(maxYearKey(tfsaRoot.path("annualLimit")))
                .as("registered/tfsa.json annualLimit latest year")
                .isGreaterThanOrEqualTo(cppLatest);
        assertThat(maxYearKey(rrspRoot.path("dollarLimit")))
                .as("registered/rrsp.json dollarLimit latest year")
                .isGreaterThanOrEqualTo(cppLatest);
    }

    /**
     * Tracked future statutory amendments ({@code src/test/resources/rules/future-amendments.json}) fail the build once
     * any published reference folder reaches their {@code effectiveYear} if {@code appliedFile} is missing or its
     * optional {@code jsonPath} value does not match {@code expectedValue}.
     */
    @Test
    void trackedFutureAmendmentsAppliedWhenTheirYearOpens() throws IOException {
        var yearsByFolder = yearPartitionedFolders();
        var root = Json.mapper().readTree(Files.readString(FUTURE_AMENDMENTS));
        assertThat(checkFutureAmendments(root, yearsByFolder))
                .as("unapplied future statutory amendments")
                .isEmpty();
    }

    @Test
    void futureAmendmentCheckVerifiesFileAndJsonPointerValue() throws IOException {
        var yearsByFolder = yearPartitionedFolders();
        var cppBehind = new TreeMap<>(yearsByFolder);
        cppBehind.put("cpp", new TreeSet<>(Set.of(Year.of(2025), Year.of(2026))));

        var matching = Json.mapper().readTree("""
                {
                  "watches": [
                    {
                      "effectiveYear": 2027,
                      "referenceFolder": "cpp",
                      "appliedFile": "cpp/2027.json",
                      "jsonPath": "/employeeRates/baseRate",
                      "expectedValue": 0.0475,
                      "summary": "CPP base rate drops to 4.75%"
                    },
                    {
                      "effectiveYear": 2099,
                      "referenceFolder": "cpp",
                      "appliedFile": "cpp/2099.json",
                      "summary": "Future watch not yet triggered"
                    }
                  ]
                }
                """);
        assertThat(checkFutureAmendments(matching, cppBehind)).isEmpty();

        var failing = Json.mapper().readTree("""
                {
                  "watches": [
                    {
                      "effectiveYear": 2027,
                      "referenceFolder": "cpp",
                      "appliedFile": "cpp/2027.json",
                      "jsonPath": "/employeeRates/baseRate",
                      "expectedValue": 0.0495,
                      "summary": "Wrong expected rate"
                    },
                    {
                      "effectiveYear": 2027,
                      "referenceFolder": "cpp",
                      "appliedFile": "cpp/2027-missing.json",
                      "summary": "Missing file when another folder reached 2027"
                    }
                  ]
                }
                """);
        var problems = checkFutureAmendments(failing, cppBehind);
        assertThat(problems).hasSize(2);
        assertThat(problems).anyMatch(p -> p.contains("/employeeRates/baseRate"));
        assertThat(problems).anyMatch(p -> p.contains("cpp/2027-missing.json"));
    }

    private static List<String> checkFutureAmendments(JsonNode root, Map<String, NavigableSet<Year>> yearsByFolder)
            throws IOException {
        var latestPublished = yearsByFolder.values().stream()
                .map(NavigableSet::last)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        var problems = new ArrayList<String>();
        for (var watch : root.path("watches")) {
            var effectiveYear = Year.of(watch.path("effectiveYear").asInt());
            var folder = watch.path("referenceFolder").asString("");
            var appliedFile = watch.path("appliedFile").asString("");
            var summary = watch.path("summary").asString("");
            if (!yearsByFolder.containsKey(folder)) {
                problems.add(effectiveYear + " (" + folder + "): unknown referenceFolder");
                continue;
            }
            if (latestPublished.isBefore(effectiveYear)) {
                continue;
            }
            var target = REFERENCE.resolve(appliedFile);
            if (appliedFile.isBlank() || !Files.isRegularFile(target)) {
                problems.add(effectiveYear + " (" + folder + "): " + summary + " — expected " + appliedFile);
                continue;
            }
            var jsonPath = watch.path("jsonPath").asString("");
            if (!jsonPath.isBlank()) {
                var expected = watch.path("expectedValue");
                var appliedRoot = Json.mapper().readTree(Files.readString(target));
                var actual = appliedRoot.at(jsonPath);
                if (actual.isMissingNode()) {
                    problems.add(effectiveYear + " (" + folder + "): " + summary + " — " + appliedFile + " missing "
                            + jsonPath);
                } else if (!matchesJsonValue(actual, expected)) {
                    problems.add(effectiveYear + " (" + folder + "): " + summary + " — " + appliedFile + " at "
                            + jsonPath + " was " + actual + ", expected " + expected);
                }
            }
        }
        return problems;
    }

    private static boolean matchesJsonValue(JsonNode actual, JsonNode expected) {
        if (actual.isNumber() && expected.isNumber()) {
            return actual.decimalValue().compareTo(expected.decimalValue()) == 0;
        }
        return actual.equals(expected);
    }

    private static Map<String, NavigableSet<Year>> yearPartitionedFolders() throws IOException {
        var result = new TreeMap<String, NavigableSet<Year>>();
        try (var paths = Files.walk(REFERENCE)) {
            for (var path : paths.sorted().toList()) {
                if (path.equals(REFERENCE)) {
                    continue;
                }
                var rel = REFERENCE.relativize(path);
                var fileName = rel.getFileName().toString();
                var parent = rel.getParent();
                if (parent == null) {
                    continue;
                }
                var parentKey = parent.toString().replace('\\', '/');
                if (Files.isDirectory(path) && YEAR_DIR.matcher(fileName).matches()) {
                    result.computeIfAbsent(parentKey, _ -> new TreeSet<>()).add(Year.parse(fileName));
                } else if (Files.isRegularFile(path)) {
                    var m = YEAR_FILE.matcher(fileName);
                    if (m.matches()) {
                        result.computeIfAbsent(parentKey, _ -> new TreeSet<>()).add(Year.parse(m.group(1)));
                    }
                }
            }
        }
        return result;
    }

    private Year maxYearKey(JsonNode node) {
        var years = new TreeSet<Year>();
        node.properties().forEach(entry -> years.add(Year.parse(entry.getKey())));
        assertThat(years).as("year keys present").isNotEmpty();
        return years.last();
    }
}
