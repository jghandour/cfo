package com.jagsits.financial.personal.benefit.cpp.specification;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * The figures the model reads. Published annual amounts (YMPE, YAMPE, basic exemptions, unrounded YMPE, employee base
 * contribution rates, and Pension Index ratios) are read directly from the stored JSON reference files under
 * {@code src/main/resources/reference/cpp/} (docs/testing.md, Reference models: Independence is the point); statutory
 * rules and fixed statutory constants remain here. The Act's words are cited where each is used (CppModel).
 */
final class CppLaw {

    private static final Path CPP_REFERENCE_DIR = Path.of("src/main/resources/reference/cpp");
    private static final Pattern YEAR_FILE = Pattern.compile("(\\d{4})\\.json");

    private record ReferenceData(
            Map<Year, BigDecimal> ympe,
            Map<Year, BigDecimal> basicExemption,
            Map<Year, BigDecimal> yampe,
            Year lastPublished,
            BigDecimal lastPublishedYmpeBeforeRounding,
            NavigableMap<Year, BigDecimal> employeeBaseRates,
            BigDecimal earliestEmployeeBaseRate,
            Map<Year, BigDecimal> pensionIndexRatios) {}

    private static final ReferenceData REFERENCE = loadReferenceData();

    /**
     * Published Maximum Pensionable Earnings (s. 18), from {@code cpp/ympe-history.json} and {@code cpp/<year>.json}.
     */
    static final Map<Year, BigDecimal> YMPE = REFERENCE.ympe();

    /** Published Basic Exemption (s. 20), from {@code cpp/retirement-pension.json} and {@code cpp/<year>.json}. */
    static final Map<Year, BigDecimal> BASIC_EXEMPTION = REFERENCE.basicExemption();

    /**
     * Published Additional Maximum Pensionable Earnings (s. 18.1), from {@code cpp/ympe-history.json} and
     * {@code cpp/<year>.json}.
     */
    static final Map<Year, BigDecimal> YAMPE = REFERENCE.yampe();

    /** The last published year: after it, the YMPE and YAMPE are s. 18's and 18.1's chain on the planner's wages. */
    static final Year LAST_PUBLISHED = REFERENCE.lastPublished();

    /**
     * Latest published year's T4127 Table 8.3 "YMPE Before Rounding" (from the latest {@code cpp/<year>.json}):
     * s. 18(1)(c) indexes the next year's from it.
     */
    static final BigDecimal LAST_PUBLISHED_YMPE_BEFORE_ROUNDING = REFERENCE.lastPublishedYmpeBeforeRounding();

    private static final NavigableMap<Year, BigDecimal> EMPLOYEE_BASE_RATES = REFERENCE.employeeBaseRates();
    private static final BigDecimal EARLIEST_EMPLOYEE_BASE_RATE = REFERENCE.earliestEmployeeBaseRate();

    /**
     * Schedule 1's contribution rate for employees (and for the self-employed twice it), read from
     * {@code cpp/<year>.json} ({@code employeeRates.baseRate}), carrying the latest published rate forward.
     */
    static BigDecimal employeeBaseRate(Year year) {
        var entry = EMPLOYEE_BASE_RATES.floorEntry(year);
        return entry != null ? entry.getValue() : EARLIEST_EMPLOYEE_BASE_RATE;
    }

    /** s. 18(2), 18.1(2). */
    static final BigDecimal ROUNDING_MULTIPLE = BigDecimal.valueOf(100);

    /** s. 18.1(1)(b), from 2025. */
    static final BigDecimal YAMPE_FACTOR = new BigDecimal("1.14");

    /** s. 20(2). */
    static final BigDecimal BASIC_EXEMPTION_AFTER_1997 = new BigDecimal("3500");

    /** s. 49. */
    static final YearMonth CONTRIBUTORY_PERIOD_START = YearMonth.parse("1966-01");

    /** s. 49.1. */
    static final YearMonth FIRST_ADDITIONAL_START = YearMonth.parse("2019-01");

    /** s. 49.2. */
    static final YearMonth SECOND_ADDITIONAL_START = YearMonth.parse("2024-01");

    static final int CONTRIBUTORY_AGE = 18;
    static final int EARLIEST_AGE = 60;
    static final int STANDARD_AGE = 65;
    static final int LATEST_AGE = 70;

    /**
     * The first month an election to stop contributing is made in, form CPT30's (the prescribed form, s. 12(1.1)(a)):
     * "The earliest day you are eligible to complete, sign, and date this election form is the day after you turned
     * 65".
     */
    static YearMonth firstElectionMonth(LocalDate birthDate) {
        return YearMonth.from(birthDate.plusYears(STANDARD_AGE).plusDays(1));
    }

    /**
     * The last: CPT30's "at least 65 years of age, but under 70", 70 attained at the beginning of the birthday
     * (Interpretation Act s. 30; s. 2(2) deems ages only in the Act's provisions), so the day before's month.
     */
    static YearMonth lastElectionMonth(LocalDate birthDate) {
        return YearMonth.from(birthDate.plusYears(LATEST_AGE).minusDays(1));
    }

    /** s. 46(1)(a), (b), (c). */
    static final BigDecimal BASE_RATE = new BigDecimal("0.25");

    static final BigDecimal FIRST_ADDITIONAL_RATE = new BigDecimal("0.0833");
    static final BigDecimal SECOND_ADDITIONAL_RATE = new BigDecimal("0.3333");

    /** s. 42(1) "basic number of contributory months". */
    static final int BASIC_NUMBER_OF_CONTRIBUTORY_MONTHS = 120;

    /** s. 57(3); s. 48(2)(a)(ii). */
    static final int SURVIVOR_MONTHS = 36;

    /** s. 44(3)(a), (b). */
    static final int SURVIVOR_SHARE_OF_YEARS = 3;

    static final int SURVIVOR_LEAST_YEARS = 3;
    static final int SURVIVOR_ENOUGH_YEARS = 10;

    /** s. 44(1)(d)(ii); (i) before, on conditions. */
    static final YearMonth SURVIVOR_PENSION_FOR_ALL = YearMonth.parse("2019-01");

    /** s. 44(1)(d)(i)(B)(I); s. 58(1)(a)(ii). */
    static final int SURVIVOR_LEAST_AGE = 35;

    static final int SURVIVOR_UNREDUCED_AGE = 45;

    /** s. 58(1)(a.1)(ii), (b); s. 58(2). */
    static final BigDecimal SURVIVOR_UNDER_65_RATE = new BigDecimal("0.375");

    static final BigDecimal SURVIVOR_65_RATE = new BigDecimal("0.6");
    static final BigDecimal OWN_PENSION_OFFSET = new BigDecimal("0.4");

    /** s. 58(2)(a) to (d). */
    static final YearMonth OWN_PENSION_OFFSET_FROM = YearMonth.parse("1998-01");

    static final int OWN_PENSION_OFFSET_BORN_FROM = 1933;
    static final int OLD_CEILING_PRECEDING_YEARS = 2;

    /** s. 58(6). */
    static final YearMonth DISABILITY_COMBINED_FROM = YearMonth.parse("1998-01");

    static final BigDecimal DISABILITY_COMBINED_LESSER_SHARE = new BigDecimal("0.6");
    static final BigDecimal DISABILITY_COMBINED_CEILING_SHARE = new BigDecimal("0.75");

    /** s. 58(1.1). */
    static final BigDecimal FLAT_RATE_1986 = new BigDecimal("91.06");

    static final Year FLAT_RATE_YEAR = Year.of(1986);

    /**
     * The Pension Index's ratio to the year before's (s. 43, 45(2)(b)), to three decimals (Regulations s. 62(3)), read
     * from {@code cpp/retirement-pension.json} ({@code pensionIndexRatios}).
     */
    static final Map<Year, BigDecimal> PENSION_INDEX_RATIOS = REFERENCE.pensionIndexRatios();

    /** s. 57(1)(b), (1.1), (1.2), (1)(a). */
    static final BigDecimal DEATH_BENEFIT = new BigDecimal("2500");

    static final BigDecimal DEATH_BENEFIT_CAP = new BigDecimal("2500");
    static final BigDecimal DEATH_BENEFIT_ADDITIONAL = new BigDecimal("5000");
    static final BigDecimal DEATH_BENEFIT_PENSION_MONTHS = BigDecimal.valueOf(6);
    static final BigDecimal DEATH_BENEFIT_YMPE_SHARE = new BigDecimal("0.1");

    /** s. 59.1(1.1), (3), (5), C. */
    static final BigDecimal PRB_BASE_RATE = new BigDecimal("0.00625");

    static final BigDecimal PRB_FIRST_ADDITIONAL_RATE = new BigDecimal("0.00208");
    static final BigDecimal PRB_SECOND_ADDITIONAL_RATE = new BigDecimal("0.00833");

    /** s. 65.1(9), (7)(c), (8)(b)(ii), (11)(b). */
    static final BigDecimal SHARE_RATE = new BigDecimal("0.5");

    static final int NON_CONTRIBUTOR_AGE = 60;
    static final int NON_CONTRIBUTOR_END_AGE = 70;
    static final int MONTHS_AFTER_SEPARATION = 12;

    /** s. 48.1, 48.2. */
    static final int ADDITIONAL_MONTHS = 480;

    /** s. 51(1.1). */
    static final Map<Year, BigDecimal> FIRST_ADDITIONAL_PHASE_IN = Map.of(
            Year.of(2019), new BigDecimal("0.15"),
            Year.of(2020), new BigDecimal("0.3"),
            Year.of(2021), new BigDecimal("0.5"),
            Year.of(2022), new BigDecimal("0.75"));

    /** s. 46(7), Regulations s. 78.3, 78.4. */
    static final int ADJUSTMENT_MONTHS = 60;

    /**
     * The largest adjustment factor: s. 46(3.1), Regulations s. 78.4's 1 + 60 × 0.0070 (above s. 46(3)'s Minister's
     * factor); s. 46(4)'s F2 is at most 1, so its factor is no more than F1.
     */
    static final BigDecimal MOST_ADJUSTMENT_FACTOR = new BigDecimal("1.42");

    /** s. 53.3(1), Q and R. */
    static final int ATTRIBUTION_MONTHS = 36;

    static final BigDecimal ATTRIBUTION_FLOOR = new BigDecimal("0.4");

    /** s. 53.3(1), 53.4(1): A to E. */
    static final int ATTRIBUTION_YEARS = 5;

    /** s. 51.1(1), 51.2(1): A to F. */
    static final int DROP_IN_YEARS = 6;

    static final BigDecimal DROP_IN_SHARE = new BigDecimal("0.7");

    /** s. 51(1)(b)(ii), (c)(ii). */
    static final int DROP_IN_EARLIER_MONTHS = 72;

    /** s. 69. */
    static final int DISABILITY_WAITING_MONTHS = 4;

    static final int DISABILITY_WAITING_WAIVED_YEARS = 5;

    /** s. 56(1)(b). */
    static final BigDecimal DISABILITY_RETIREMENT_SHARE = new BigDecimal("0.75");

    /** s. 56(4), (4.1); s. 48(2)(a)(i), (i.1). */
    static final int DISABILITY_MONTHS = 48;

    static final int DISABILITY_MONTHS_1997 = 24;

    /** s. 56(2). */
    static final BigDecimal DISABILITY_FLAT_RATE_1986 = new BigDecimal("91.06");

    static final BigDecimal DISABILITY_FLAT_RATE_1987 = new BigDecimal("233.38");

    /** s. 59.2. */
    static final BigDecimal POST_RETIREMENT_DISABILITY_2019 = new BigDecimal("485.20");

    /** s. 44(2)(a)(i), (i.1); (4)(a), (b). */
    static final int DISABILITY_LAST_YEARS = 6;

    static final int DISABILITY_OF_LAST_YEARS = 4;
    static final int DISABILITY_LONG_YEARS = 25;
    static final int DISABILITY_OF_LAST_YEARS_LONG = 3;

    /** s. 44(2.2)(b)(i). */
    static final int FAMILY_ALLOWANCE_DEEMED_AGE = 7;

    /** Regulations s. 77(1)(c): "a qualified dependant under seven years of age". */
    static final int FAMILY_ALLOWANCE_CHILD_AGE = 7;

    /**
     * S.C. 2007, c. 11, s. 36 (read at Justice Laws 2026-10-31): s. 44(2)(a)(i.1) applies to an application made from
     * the month it came into force (March 3, 2008: s. 44's version from 2008-03-03); (2), for a contributor in s.
     * 44(1)(b)(ii), only if deemed disabled no earlier than 15 months before that month.
     */
    static final YearMonth DISABILITY_LONG_YEARS_APPLIED_FROM = YearMonth.parse("2008-03");

    static final YearMonth DISABILITY_LONG_YEARS_LATE_FROM = DISABILITY_LONG_YEARS_APPLIED_FROM.minusMonths(15);

    /**
     * The planner's: a disability deemed before 1998, when s. 44(2)(a)'s "four of the last six calendar years" took
     * effect (S.C. 1997, c. 40), is one the request states a disability pension was approved for: the Act's earlier
     * tests aren't the model's.
     */
    static final Year MINIMUM_QUALIFYING_PERIOD_FROM = Year.of(1998);

    /** s. 44(1)(h)(i); s. 70.01. */
    static final YearMonth POST_RETIREMENT_DISABILITY_FROM = YearMonth.parse("2019-01");

    /** s. 59(1), (2). */
    static final BigDecimal CHILD_BENEFIT_1991 = new BigDecimal("113.14");

    static final BigDecimal CHILD_BENEFIT_1992_ADDED = new BigDecimal("35");
    static final BigDecimal PART_TIME_STUDENT_SHARE = new BigDecimal("0.5");

    /** s. 42(1) "dependent child". */
    static final int DEPENDENT_CHILD_AGE = 18;

    static final int STUDENT_CHILD_AGE = 25;

    /** s. 20(1). */
    static final BigDecimal EXEMPTION_YMPE_SHARE = new BigDecimal("0.1");

    /** s. 51(1), B (a). */
    static final LocalDate DISABLED_AFTER_60_BORN_AFTER = LocalDate.parse("1932-12-31");

    static final YearMonth DISABLED_AFTER_60_PENSION_FROM = YearMonth.parse("1998-01");
    static final int DISABLED_AFTER_60_AGE = 60;

    /** s. 48(4)(a)(i). */
    static BigDecimal dropoutShare(YearMonth firstPayment) {
        if (firstPayment.getYear() < 2012) {
            return new BigDecimal("0.15");
        }
        return firstPayment.getYear() < 2014 ? new BigDecimal("0.16") : new BigDecimal("0.17");
    }

    /**
     * s. 46(3)'s factor before 2011, fixed by the Minister on the Chief Actuary's advice: the Office of the Chief
     * Actuary's Actuarial Adjustment Factor Study, 2003, 0.5% a month either way.
     */
    private static final BigDecimal MINISTERS_FACTOR = new BigDecimal("0.005");

    /** CPP Regulations s. 78.3, B; before 2011, s. 46(3)'s. */
    static BigDecimal reductionPerMonth(YearMonth firstPayment) {
        int year = requireAfter1986(firstPayment);
        if (year < 2011) {
            return MINISTERS_FACTOR;
        }
        return year >= 2016
                ? new BigDecimal("0.0060")
                : new BigDecimal("0.0050").add(new BigDecimal("0.0002").multiply(BigDecimal.valueOf(year - 2011L)));
    }

    /** CPP Regulations s. 78.4, B; before 2011, s. 46(3)'s. */
    static BigDecimal increasePerMonth(YearMonth firstPayment) {
        int year = requireAfter1986(firstPayment);
        if (year < 2011) {
            return MINISTERS_FACTOR;
        }
        return switch (year) {
            case 2011 -> new BigDecimal("0.0057");
            case 2012 -> new BigDecimal("0.0064");
            default -> new BigDecimal("0.0070");
        };
    }

    private static int requireAfter1986(YearMonth firstPayment) {
        // s. 46(3): none started early before 1987.
        if (firstPayment.getYear() < 1987) {
            throw new IllegalArgumentException("No adjustment factor before 1987: " + firstPayment);
        }
        return firstPayment.getYear();
    }

    private static ReferenceData loadReferenceData() {
        JsonNode history = readJson(CPP_REFERENCE_DIR.resolve("ympe-history.json"));
        JsonNode retirement = readJson(CPP_REFERENCE_DIR.resolve("retirement-pension.json"));

        var ympe = readYearDecimals(history.path("ympe"));
        var yampe = readYearDecimals(history.path("yampe"));

        var yearNodes = discoverYearFiles();
        if (yearNodes.isEmpty()) {
            throw new IllegalStateException("No CPP year reference files found in " + CPP_REFERENCE_DIR);
        }

        var basicExemption = new TreeMap<Year, BigDecimal>();
        var employeeBaseRates = new TreeMap<Year, BigDecimal>();
        for (var entry : yearNodes.entrySet()) {
            Year year = entry.getKey();
            JsonNode node = entry.getValue();
            ympe.put(year, decimal(node, "ympe"));
            JsonNode yampeNode = node.path("yampe");
            if (yampeNode.isNumber() && yampeNode.decimalValue().signum() > 0) {
                yampe.put(year, yampeNode.decimalValue());
            }
            basicExemption.put(year, decimal(node, "basicExemption"));
            employeeBaseRates.put(year, decimal(node.path("employeeRates"), "baseRate"));
        }

        JsonNode calculation = retirement.path("calculation");
        int fixedFrom = calculation.path("basicExemptionFixedFrom").asInt();
        BigDecimal fixedExemption = decimal(calculation, "basicExemption");
        BigDecimal exemptionRoundTo = decimal(calculation, "basicExemptionRoundTo");
        NavigableMap<Year, BigDecimal> exemptionRates = readYearDecimals(calculation.path("basicExemptionYmpeRates"));
        for (var entry : ympe.entrySet()) {
            Year year = entry.getKey();
            if (basicExemption.containsKey(year)) {
                continue;
            }
            if (year.getValue() >= fixedFrom) {
                basicExemption.put(year, fixedExemption);
            } else {
                var rateEntry =
                        requireNonNull(exemptionRates.floorEntry(year), "No basicExemptionYmpeRates entry for " + year);
                BigDecimal computed = entry.getValue()
                        .multiply(rateEntry.getValue())
                        .divide(exemptionRoundTo, 0, RoundingMode.FLOOR)
                        .multiply(exemptionRoundTo);
                basicExemption.put(year, computed);
            }
        }

        var latest = requireNonNull(yearNodes.lastEntry());
        Year lastPublished = latest.getKey();
        BigDecimal lastPublishedYmpeBeforeRounding = decimal(latest.getValue(), "ympeBeforeRounding");
        BigDecimal earliestEmployeeBaseRate =
                requireNonNull(employeeBaseRates.firstEntry()).getValue();
        var pensionIndexRatios = readYearDecimals(retirement.path("pensionIndexRatios"));

        return new ReferenceData(
                Collections.unmodifiableMap(ympe),
                Collections.unmodifiableMap(basicExemption),
                Collections.unmodifiableMap(yampe),
                lastPublished,
                lastPublishedYmpeBeforeRounding,
                Collections.unmodifiableNavigableMap(employeeBaseRates),
                earliestEmployeeBaseRate,
                Collections.unmodifiableMap(pensionIndexRatios));
    }

    private static NavigableMap<Year, JsonNode> discoverYearFiles() {
        var yearNodes = new TreeMap<Year, JsonNode>();
        try (var files = Files.list(CPP_REFERENCE_DIR)) {
            files.forEach(path -> {
                Path fileName = path.getFileName();
                if (fileName == null) {
                    return;
                }
                Matcher matcher = YEAR_FILE.matcher(fileName.toString());
                if (matcher.matches()) {
                    Year year = Year.parse(matcher.group(1));
                    yearNodes.put(year, readJson(path));
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list CPP reference files in " + CPP_REFERENCE_DIR, e);
        }
        return yearNodes;
    }

    private static JsonNode readJson(Path path) {
        try {
            return Json.mapper().readTree(Files.readString(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read CPP reference file " + path, e);
        }
    }

    private static NavigableMap<Year, BigDecimal> readYearDecimals(JsonNode objectNode) {
        var map = new TreeMap<Year, BigDecimal>();
        for (var entry : objectNode.properties()) {
            JsonNode value = entry.getValue();
            if (!value.isNumber()) {
                throw new IllegalStateException("Expected number for year " + entry.getKey() + ", got " + value);
            }
            map.put(Year.parse(entry.getKey()), value.decimalValue());
        }
        return map;
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (!child.isNumber()) {
            throw new IllegalStateException("Expected numeric field '" + field + "', got " + child);
        }
        return child.decimalValue();
    }

    private CppLaw() {}
}
