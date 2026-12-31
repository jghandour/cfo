package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Published corporate tax amounts, payment thresholds, loss transitional years and federal holidays read directly from
 * {@code src/main/resources/reference/} (docs/testing.md, Reference models: Independence is the point).
 */
final class CorporateReferenceData {

    private static final Path REFERENCE = Path.of("src/main/resources/reference");
    private static final Path CORPORATE = REFERENCE.resolve("tax/corporate");

    private static final NavigableMap<Integer, FederalYear> FEDERAL_BY_YEAR = loadFederalByYear();
    private static final NavigableMap<Integer, OntarioYear> ONTARIO_BY_YEAR = loadOntarioByYear();
    private static final FederalPayments FEDERAL_PAYMENTS = loadFederalPayments();
    private static final OntarioPayments ONTARIO_PAYMENTS = loadOntarioPayments();
    private static final Losses LOSSES = loadLosses();
    private static final HolidaySchedule FEDERAL_HOLIDAYS = loadHolidays(REFERENCE.resolve("holidays/federal.json"));
    private static final NavigableMap<LocalDate, BigDecimal> PRESCRIBED_RATES = loadPrescribedRates();

    private CorporateReferenceData() {}

    @Builder(toBuilder = true)
    record FederalYear(
            BigDecimal partIRate,
            BigDecimal abatementRate,
            BigDecimal smallBusinessDeductionRate,
            BigDecimal generalReductionRate,
            Amounts.Fraction additionalRefundableTaxRate,
            BigDecimal personalServicesRate,
            BigDecimal businessLimit,
            BigDecimal taxableCapitalFrom,
            BigDecimal taxableCapitalTo,
            BigDecimal largeCorporationRate,
            BigDecimal passiveIncomeThreshold,
            BigDecimal passiveIncomeReductionFactor,
            BigDecimal passiveIncomeBusinessLimitBase,
            Amounts.Fraction investmentRefundableRate,
            BigDecimal foreignIncomeAllowanceRate,
            Amounts.Fraction foreignTaxCreditDivisorRate,
            Amounts.Fraction dividendRefundRate,
            Amounts.Fraction partIVTaxRate,
            BigDecimal partIII1TaxRate,
            BigDecimal partIII1ArtificialTaxRate,
            BigDecimal partIIITaxRate,
            BigDecimal generalRateIncomeShare,
            BigDecimal capitalGainsNonTaxableShare,
            BigDecimal donationsNetIncomeLimitShare,
            int donationsCarryForwardYears,
            BigDecimal mealsAndEntertainmentDeductibleShare,
            BigDecimal longHaulTruckDriverMealsDeductibleShare) {

        BigDecimal taxableCapitalDivisor() {
            return taxableCapitalTo.subtract(taxableCapitalFrom).multiply(largeCorporationRate);
        }
    }

    @Builder(toBuilder = true)
    record OntarioYear(
            BigDecimal generalRate,
            List<OntarioCorporateTaxModel.Rate> smallBusinessRate,
            LocalDate smallBusinessDeductionSplit,
            BigDecimal businessLimit) {

        OntarioYear {
            smallBusinessRate = List.copyOf(smallBusinessRate);
        }
    }

    @Builder(toBuilder = true)
    record FederalPayments(
            BigDecimal instalmentsThreshold,
            BigDecimal arrearsRateAddition,
            BigDecimal penaltyRate,
            BigDecimal penaltyThreshold,
            BigDecimal penaltyNoInstalmentInterestShare,
            BigDecimal quarterlyTaxableIncomeLimit,
            BigDecimal quarterlyTaxableCapitalLimit,
            int balanceDueMonths,
            int smallCcpcBalanceDueMonths) {}

    @Builder(toBuilder = true)
    record OntarioPayments(
            BigDecimal instalmentsThreshold,
            BigDecimal penaltyRate,
            BigDecimal penaltyThreshold,
            BigDecimal penaltyNoInstalmentInterestShare) {}

    @Builder(toBuilder = true)
    record Losses(int nonCapitalLossTwentyYearsFrom) {}

    static FederalYear federal() {
        return requireNonNull(FEDERAL_BY_YEAR.lastEntry()).getValue();
    }

    static FederalYear federal(int year) {
        var entry = FEDERAL_BY_YEAR.floorEntry(year);
        return entry != null
                ? entry.getValue()
                : requireNonNull(FEDERAL_BY_YEAR.firstEntry()).getValue();
    }

    static OntarioYear ontario() {
        return requireNonNull(ONTARIO_BY_YEAR.lastEntry()).getValue();
    }

    static NavigableMap<Integer, OntarioYear> ontarioByYear() {
        return Collections.unmodifiableNavigableMap(ONTARIO_BY_YEAR);
    }

    static FederalPayments federalPayments() {
        return FEDERAL_PAYMENTS;
    }

    static OntarioPayments ontarioPayments() {
        return ONTARIO_PAYMENTS;
    }

    static Losses losses() {
        return LOSSES;
    }

    static boolean isFederalHoliday(LocalDate date) {
        return FEDERAL_HOLIDAYS.isHoliday(date);
    }

    static NavigableMap<LocalDate, BigDecimal> prescribedRates() {
        return Collections.unmodifiableNavigableMap(PRESCRIBED_RATES);
    }

    private static NavigableMap<Integer, FederalYear> loadFederalByYear() {
        var years = new TreeMap<Integer, FederalYear>();
        for (var entry : yearDirectories().entrySet()) {
            Path file = entry.getValue().resolve("federal.json");
            if (Files.isRegularFile(file)) {
                years.put(entry.getKey(), parseFederal(readJson(file)));
            }
        }
        if (years.isEmpty()) {
            throw new IllegalStateException("No federal corporate reference files found under " + CORPORATE);
        }
        return years;
    }

    private static NavigableMap<Integer, OntarioYear> loadOntarioByYear() {
        var years = new TreeMap<Integer, OntarioYear>();
        for (var entry : yearDirectories().entrySet()) {
            Path file = entry.getValue().resolve("on.json");
            if (Files.isRegularFile(file)) {
                years.put(entry.getKey(), parseOntario(readJson(file)));
            }
        }
        if (years.isEmpty()) {
            throw new IllegalStateException("No Ontario corporate reference files found under " + CORPORATE);
        }
        return years;
    }

    private static NavigableMap<Integer, Path> yearDirectories() {
        var dirs = new TreeMap<Integer, Path>();
        try (Stream<Path> entries = Files.list(CORPORATE)) {
            for (Path entry : entries.toList()) {
                Path fileName = entry.getFileName();
                if (fileName != null && Files.isDirectory(entry)) {
                    String name = fileName.toString();
                    if (name.matches("\\d{4}")) {
                        dirs.put(Integer.parseInt(name), entry);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list corporate reference directory " + CORPORATE, e);
        }
        return dirs;
    }

    private static FederalYear parseFederal(JsonNode root) {
        JsonNode partI = root.required("partI");
        JsonNode grinds = root.required("businessLimitGrinds");
        JsonNode capital = grinds.required("taxableCapital");
        JsonNode passive = grinds.required("passiveIncome");
        JsonNode investment = root.required("investmentIncome");
        JsonNode donations = root.required("donations");
        return FederalYear.builder()
                .partIRate(partI.required("rate").decimalValue())
                .abatementRate(partI.required("abatementRate").decimalValue())
                .smallBusinessDeductionRate(
                        partI.required("smallBusinessDeductionRate").decimalValue())
                .generalReductionRate(partI.required("generalReductionRate").decimalValue())
                .additionalRefundableTaxRate(fraction(partI.required("additionalRefundableTaxRate")))
                .personalServicesRate(partI.required("personalServicesRate").decimalValue())
                .businessLimit(root.required("businessLimit").decimalValue())
                .taxableCapitalFrom(capital.required("from").decimalValue())
                .taxableCapitalTo(capital.required("to").decimalValue())
                .largeCorporationRate(capital.required("largeCorporationRate").decimalValue())
                .passiveIncomeThreshold(passive.required("threshold").decimalValue())
                .passiveIncomeReductionFactor(
                        passive.required("reductionFactor").decimalValue())
                .passiveIncomeBusinessLimitBase(
                        passive.required("businessLimitBase").decimalValue())
                .investmentRefundableRate(fraction(investment.required("refundableRate")))
                .foreignIncomeAllowanceRate(
                        investment.required("foreignIncomeAllowanceRate").decimalValue())
                .foreignTaxCreditDivisorRate(fraction(investment.required("foreignTaxCreditDivisorRate")))
                .dividendRefundRate(fraction(root.required("dividendRefundRate")))
                .partIVTaxRate(fraction(root.required("partIVTaxRate")))
                .partIII1TaxRate(root.required("partIII1TaxRate").decimalValue())
                .partIII1ArtificialTaxRate(
                        root.required("partIII1ArtificialTaxRate").decimalValue())
                .partIIITaxRate(root.required("partIIITaxRate").decimalValue())
                .generalRateIncomeShare(
                        root.required("grip").required("generalRateIncomeShare").decimalValue())
                .capitalGainsNonTaxableShare(root.required("capitalDividendAccount")
                        .required("capitalGainsNonTaxableShare")
                        .decimalValue())
                .donationsNetIncomeLimitShare(
                        donations.required("netIncomeLimitShare").decimalValue())
                .donationsCarryForwardYears(
                        donations.required("carryForwardYears").intValue())
                .mealsAndEntertainmentDeductibleShare(
                        root.required("mealsAndEntertainmentDeductibleShare").decimalValue())
                .longHaulTruckDriverMealsDeductibleShare(
                        root.required("longHaulTruckDriverMealsDeductibleShare").decimalValue())
                .build();
    }

    private static OntarioYear parseOntario(JsonNode root) {
        var rates = new ArrayList<OntarioCorporateTaxModel.Rate>();
        for (JsonNode entry : root.required("smallBusinessRate")) {
            rates.add(OntarioCorporateTaxModel.Rate.builder()
                    .from(LocalDate.parse(entry.required("from").asString()))
                    .rate(entry.required("rate").decimalValue())
                    .build());
        }
        return OntarioYear.builder()
                .generalRate(root.required("generalRate").decimalValue())
                .smallBusinessRate(rates)
                .smallBusinessDeductionSplit(LocalDate.parse(
                        root.required("smallBusinessDeductionSplit").asString()))
                .businessLimit(root.required("businessLimit").decimalValue())
                .build();
    }

    private static FederalPayments loadFederalPayments() {
        JsonNode root = readJson(CORPORATE.resolve("payments/federal.json"));
        JsonNode instalments = root.required("instalments");
        JsonNode quarterly = instalments.required("quarterly");
        JsonNode penalty = instalments.required("penalty");
        JsonNode balanceDue = root.required("balanceDue");
        return FederalPayments.builder()
                .instalmentsThreshold(instalments.required("threshold").decimalValue())
                .arrearsRateAddition(instalments.required("arrearsRateAddition").decimalValue())
                .penaltyRate(penalty.required("rate").decimalValue())
                .penaltyThreshold(penalty.required("threshold").decimalValue())
                .penaltyNoInstalmentInterestShare(
                        penalty.required("noInstalmentInterestShare").decimalValue())
                .quarterlyTaxableIncomeLimit(
                        quarterly.required("taxableIncomeLimit").decimalValue())
                .quarterlyTaxableCapitalLimit(
                        quarterly.required("taxableCapitalLimit").decimalValue())
                .balanceDueMonths(balanceDue.required("monthsAfterYearEnd").intValue())
                .smallCcpcBalanceDueMonths(
                        balanceDue.required("smallCcpcMonthsAfterYearEnd").intValue())
                .build();
    }

    private static OntarioPayments loadOntarioPayments() {
        JsonNode root = readJson(CORPORATE.resolve("payments/on.json"));
        JsonNode instalments = root.required("instalments");
        JsonNode penalty = instalments.required("penalty");
        return OntarioPayments.builder()
                .instalmentsThreshold(instalments.required("threshold").decimalValue())
                .penaltyRate(penalty.required("rate").decimalValue())
                .penaltyThreshold(penalty.required("threshold").decimalValue())
                .penaltyNoInstalmentInterestShare(
                        penalty.required("noInstalmentInterestShare").decimalValue())
                .build();
    }

    private static NavigableMap<LocalDate, BigDecimal> loadPrescribedRates() {
        JsonNode root = readJson(REFERENCE.resolve("tax/prescribed-rates.json"));
        var map = new TreeMap<LocalDate, BigDecimal>();
        for (JsonNode entry : root.required("rates")) {
            map.put(
                    LocalDate.parse(entry.required("from").asString()),
                    entry.required("rate").decimalValue());
        }
        return map;
    }

    private static Losses loadLosses() {
        JsonNode root = readJson(REFERENCE.resolve("tax/losses.json"));
        return Losses.builder()
                .nonCapitalLossTwentyYearsFrom(
                        root.required("nonCapitalLossTwentyYearsFrom").intValue())
                .build();
    }

    private static Amounts.Fraction fraction(JsonNode node) {
        return new Amounts.Fraction(
                node.required("numerator").longValue(),
                node.required("denominator").longValue());
    }

    private static JsonNode readJson(Path path) {
        try {
            return Json.mapper().readTree(Files.readString(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read reference data " + path, e);
        }
    }

    private static HolidaySchedule loadHolidays(Path path) {
        JsonNode root = readJson(path);
        var weekly = EnumSet.noneOf(DayOfWeek.class);
        for (JsonNode day : root.required("weekly")) {
            weekly.add(DayOfWeek.valueOf(day.asString()));
        }
        var rules = new ArrayList<HolidayRule>();
        for (JsonNode entry : root.required("days")) {
            JsonNode rule = entry.required("rule");
            String type = rule.required("_type").asString();
            rules.add(
                    switch (type) {
                        case "FIXED" ->
                            HolidayRule.fixed(
                                    MonthDay.parse(rule.required("day").asString()),
                                    rule.required("sundayMovesToMonday").booleanValue());
                        case "FROM_EASTER" ->
                            HolidayRule.fromEaster(rule.required("days").intValue());
                        case "WEEKDAY_BEFORE" ->
                            HolidayRule.weekdayBefore(
                                    MonthDay.parse(rule.required("day").asString()),
                                    DayOfWeek.valueOf(rule.required("weekday").asString()));
                        case "NTH_WEEKDAY" ->
                            HolidayRule.nthWeekday(
                                    rule.required("month").intValue(),
                                    DayOfWeek.valueOf(rule.required("weekday").asString()),
                                    rule.required("nth").intValue());
                        case "AFTER_WEEKEND" ->
                            HolidayRule.afterWeekend(
                                    MonthDay.parse(rule.required("day").asString()),
                                    rule.required("days").intValue());
                        default -> throw new IllegalArgumentException("Unknown holiday rule type: " + type);
                    });
        }
        return new HolidaySchedule(weekly, rules);
    }

    private interface HolidayRule {
        @Nullable
        LocalDate in(int year, LocalDate easter);

        static HolidayRule fixed(MonthDay day, boolean sundayMovesToMonday) {
            return (year, easter) -> {
                LocalDate d = day.atYear(year);
                return sundayMovesToMonday && d.getDayOfWeek() == DayOfWeek.SUNDAY ? d.plusDays(1) : d;
            };
        }

        static HolidayRule fromEaster(int days) {
            return (year, easter) -> easter.plusDays(days);
        }

        static HolidayRule weekdayBefore(MonthDay day, DayOfWeek weekday) {
            return (year, easter) -> day.atYear(year).with(TemporalAdjusters.previous(weekday));
        }

        static HolidayRule nthWeekday(int month, DayOfWeek weekday, int nth) {
            return (year, easter) ->
                    Year.of(year).atMonth(month).atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(nth, weekday));
        }

        static HolidayRule afterWeekend(MonthDay day, int days) {
            return (year, easter) -> {
                LocalDate d = day.atYear(year);
                DayOfWeek dow = d.getDayOfWeek();
                return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY ? d.plusDays(days) : null;
            };
        }
    }

    private static final class HolidaySchedule {
        private final Set<DayOfWeek> weekly;
        private final List<HolidayRule> rules;
        private final ConcurrentHashMap<Integer, Set<LocalDate>> holidaysCache = new ConcurrentHashMap<>();

        private HolidaySchedule(Set<DayOfWeek> weekly, List<HolidayRule> rules) {
            this.weekly = Set.copyOf(weekly);
            this.rules = List.copyOf(rules);
        }

        boolean isHoliday(LocalDate d) {
            if (weekly.contains(d.getDayOfWeek())) {
                return true;
            }
            return holidaysCache.computeIfAbsent(d.getYear(), this::datesIn).contains(d);
        }

        private Set<LocalDate> datesIn(int year) {
            LocalDate easter = easter(year);
            var dates = new HashSet<LocalDate>();
            for (HolidayRule rule : rules) {
                LocalDate d = rule.in(year, easter);
                if (d != null) {
                    dates.add(d);
                }
            }
            return Set.copyOf(dates);
        }

        /** Easter Sunday in the Gregorian calendar (the anonymous computus). */
        private static LocalDate easter(int year) {
            int a = year % 19;
            int b = year / 100;
            int c = year % 100;
            int d = b / 4;
            int e = b % 4;
            int f = (b + 8) / 25;
            int g = (b - f + 1) / 3;
            int h = (19 * a + b - d - g + 15) % 30;
            int i = c / 4;
            int k = c % 4;
            int l = (32 + 2 * e + 2 * i - h - k) % 7;
            int m = (a + 11 * h + 22 * l) / 451;
            int n = h + l - 7 * m + 114;
            int month = n / 31;
            int day = n % 31 + 1;
            return Year.of(year).atMonth(month).atDay(day);
        }
    }
}
