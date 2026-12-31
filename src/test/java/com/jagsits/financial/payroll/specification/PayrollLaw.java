package com.jagsits.financial.payroll.specification;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;

/**
 * The published amounts the payroll reference model reads directly from the stored JSON reference files under
 * {@code src/main/resources/reference/} (docs/testing.md, Reference models: Independence is the point), without
 * calling any production table-loader or rules class. Years are discovered dynamically from the stored files.
 */
final class PayrollLaw {

    private PayrollLaw() {}

    private static final Path REFERENCE = Path.of("src/main/resources/reference");

    private static final ObjectReader JSON =
            Json.mapper().reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private static final Pattern YEAR_FILE = Pattern.compile("^(\\d{4})\\.json$");

    private static final Pattern YEAR_DIR = Pattern.compile("^(\\d{4})$");

    // CPP: src/main/resources/reference/cpp/{year}.json

    /** A published year's CPP figures from {@code cpp/{year}.json}. */
    record CppYear(
            BigDecimal ympe,
            BigDecimal ympeBeforeRounding,
            BigDecimal yampe,
            BigDecimal baseRate,
            BigDecimal firstAdditionalRate,
            BigDecimal secondAdditionalRate,
            BigDecimal basicExemption,
            BigDecimal yampeFactor,
            int startAge,
            int endAge,
            BigDecimal actualBaseContributionShare) {}

    static final NavigableMap<Year, CppYear> CPP = loadCpp();

    /** CPP Act s. 20(2). */
    static final BigDecimal YEARS_BASIC_EXEMPTION = lastValue(CPP).basicExemption();

    /** Schedule 2's first additional rate (1%) and second (4%). */
    static final BigDecimal FIRST_ADDITIONAL_RATE = lastValue(CPP).firstAdditionalRate();

    static final BigDecimal SECOND_ADDITIONAL_RATE = lastValue(CPP).secondAdditionalRate();

    /** CPP Act s. 18.1(1)(b). */
    static final BigDecimal YAMPE_FACTOR = lastValue(CPP).yampeFactor();

    /** CPP Act s. 2(2), 12(1)(a), (d): contributions from the month after the 18th birthday's to the 70th's. */
    static final int CPP_START_AGE = lastValue(CPP).startAge();

    static final int CPP_END_AGE = lastValue(CPP).endAge();

    /**
     * CPP Regulations s. 5(5)(a): the basic exemption for each pay period, by the pays in the year an employee
     * ordinarily paid so has (weekly, bi-weekly, semi-monthly, monthly, quarterly, semi-annually, annually).
     */
    static final Map<Integer, BigDecimal> PERIOD_EXEMPTION = Map.ofEntries(
            Map.entry(2000, new BigDecimal("1.75")),
            Map.entry(240, new BigDecimal("14.58")),
            Map.entry(52, new BigDecimal("67.30")),
            Map.entry(26, new BigDecimal("134.61")),
            Map.entry(13, new BigDecimal("269.23")),
            Map.entry(24, new BigDecimal("145.83")),
            Map.entry(12, new BigDecimal("291.66")),
            Map.entry(4, new BigDecimal("875")),
            Map.entry(2, new BigDecimal("1750")),
            Map.entry(1, new BigDecimal("3500")),
            Map.entry(22, new BigDecimal("159.09")),
            Map.entry(20, new BigDecimal("175")),
            Map.entry(10, new BigDecimal("350")));

    // EI: src/main/resources/reference/ei/{year}.json

    /** Each published year's maximum insurable earnings (EI Act s. 4) and employee's premium rate (s. 66). */
    record EiYear(
            BigDecimal maximumInsurableEarnings,
            BigDecimal beforeRounding,
            BigDecimal rate,
            BigDecimal employerFactor,
            BigDecimal premiumsRefundedEarnings) {}

    static final NavigableMap<Year, EiYear> EI = loadEi();

    /** EI Act s. 68. */
    static final BigDecimal EMPLOYER_EI_FACTOR = lastValue(EI).employerFactor();

    /** SOR/97-33 s. 3(3)(a): a premium is at least $0.01. */
    static final BigDecimal MINIMUM_PREMIUM = new BigDecimal("0.01");

    /** EI Act s. 96(4), (5): the $2,000 of insurable earnings under which premiums are refunded. */
    static final BigDecimal EI_REFUND_EARNINGS = lastValue(EI).premiumsRefundedEarnings();

    // Personal tax: src/main/resources/reference/tax/personal/{year}/{federal,on}.json

    /** A published year's federal personal tax figures (published and unrounded) from {@code federal.json}. */
    record FederalTaxYear(
            List<BigDecimal> thresholds,
            List<BigDecimal> unroundedThresholds,
            List<Boolean> thresholdIndexed,
            List<BigDecimal> rates,
            BigDecimal bpafMaximum,
            BigDecimal bpafMaximumUnrounded,
            BigDecimal bpafMinimum,
            BigDecimal bpafMinimumUnrounded,
            BigDecimal canadaEmploymentAmount,
            BigDecimal canadaEmploymentAmountUnrounded,
            int ageFromAge,
            BigDecimal ageAmount,
            BigDecimal ageAmountUnrounded,
            BigDecimal ageThreshold,
            BigDecimal ageThresholdUnrounded,
            BigDecimal ageReductionRate,
            BigDecimal northernResidentsIncomeRate,
            BigDecimal minimumTaxRate,
            int minimumTaxExemptionBracket,
            BigDecimal minimumTaxDisallowedShare,
            BigDecimal minimumTaxCreditsAllowedShare) {}

    /**
     * T4127, chapter 4, Ontario, V2 (the Ontario Health Premium, not indexed): over each threshold, the rate on what's
     * over the step's base, from the step's starting premium, at most its cap.
     */
    record HealthPremiumStep(BigDecimal over, BigDecimal base, BigDecimal from, BigDecimal rate, BigDecimal cap) {}

    /** A published year's Ontario personal tax figures (published and unrounded) from {@code on.json}. */
    record OntarioTaxYear(
            List<BigDecimal> thresholds,
            List<BigDecimal> unroundedThresholds,
            List<Boolean> thresholdIndexed,
            List<BigDecimal> rates,
            BigDecimal basicPersonalAmount,
            BigDecimal basicPersonalAmountUnrounded,
            int ageFromAge,
            BigDecimal ageAmount,
            BigDecimal ageAmountUnrounded,
            BigDecimal ageThreshold,
            BigDecimal ageThresholdUnrounded,
            BigDecimal ageReductionRate,
            BigDecimal surtaxFirst,
            BigDecimal surtaxFirstUnrounded,
            BigDecimal surtaxSecond,
            BigDecimal surtaxSecondUnrounded,
            BigDecimal surtaxFirstRate,
            BigDecimal surtaxSecondRate,
            BigDecimal reductionBasic,
            BigDecimal reductionBasicUnrounded,
            BigDecimal reductionDependant,
            BigDecimal reductionDependantUnrounded,
            List<HealthPremiumStep> healthPremium,
            BigDecimal liftMaximum,
            BigDecimal liftReductionRate,
            BigDecimal liftThreshold) {}

    static final NavigableMap<Year, FederalTaxYear> FEDERAL_TAX = loadFederalTax();

    static final NavigableMap<Year, OntarioTaxYear> ONTARIO_TAX = loadOntarioTax();

    /** The first year whose published reference files are stored. */
    static final Year FIRST_PUBLISHED = FEDERAL_TAX.firstKey();

    /** The last year whose published reference files are stored: later years are indexed by each statute. */
    static final Year LAST_PUBLISHED = FEDERAL_TAX.lastKey();

    static FederalTaxYear federalTax(Year year) {
        Year published =
                year.isBefore(FIRST_PUBLISHED) ? FIRST_PUBLISHED : year.isAfter(LAST_PUBLISHED) ? LAST_PUBLISHED : year;
        return Objects.requireNonNull(FEDERAL_TAX.get(published));
    }

    static OntarioTaxYear ontarioTax(Year year) {
        Year published =
                year.isBefore(FIRST_PUBLISHED) ? FIRST_PUBLISHED : year.isAfter(LAST_PUBLISHED) ? LAST_PUBLISHED : year;
        return Objects.requireNonNull(ONTARIO_TAX.get(published));
    }

    // Federal withholding: Income Tax Regulations Schedule I (payroll/remuneration-ranges/federal.json)

    /** Schedule I s. 1's pay periods, by its paragraphs (a) to (h). */
    enum PayPeriod {
        DAILY,
        WEEKLY,
        BI_WEEKLY,
        SEMI_MONTHLY,
        MONTHLY_12,
        MONTHLY_10,
        FOUR_WEEK,
        PERIODS_22
    }

    /** One of Schedule I s. 1's subparagraphs: ranges each {@code increment} wide from {@code from} to {@code upTo}. */
    record Ranges(BigDecimal from, BigDecimal increment, BigDecimal upTo) {}

    /** One of Schedule I s. 2's paragraphs: personal credits up to {@code upTo} count as {@code midpoint}. */
    record CreditRange(BigDecimal upTo, BigDecimal midpoint) {}

    private static final JsonNode SCHEDULE_I_JSON = read("payroll/remuneration-ranges/federal.json");

    /** Schedule I s. 1. No year is named: the Schedule is the same every year until amended. */
    static final Map<PayPeriod, List<Ranges>> SCHEDULE_I = loadScheduleI(SCHEDULE_I_JSON);

    /** Schedule I s. 2 (a) to (j); past them, (k), the personal credits themselves. */
    static final List<CreditRange> PERSONAL_CREDIT_RANGES = loadPersonalCreditRanges(SCHEDULE_I_JSON);

    // Non-periodic withholding: payroll/non-periodic/{federal,on}.json

    private static final JsonNode NON_PERIODIC_FEDERAL = read("payroll/non-periodic/federal.json");

    private static final JsonNode NON_PERIODIC_ONTARIO = read("payroll/non-periodic/on.json");

    /** Income Tax Regulations s. 103(1)(a). */
    static final BigDecimal FEDERAL_FLAT_RATE = decimal(child(NON_PERIODIC_FEDERAL, "lowIncome"), "rate");

    static final BigDecimal FLAT_RATE_LIMIT = decimal(child(NON_PERIODIC_FEDERAL, "lowIncome"), "remunerationUpTo");

    /** T4127, chapter 4: Ontario's share of the 15% flat rate on bonuses when annual income is $5,000 or less. */
    static final BigDecimal ONTARIO_FLAT_RATE = decimal(child(NON_PERIODIC_ONTARIO, "lowIncome"), "rate");

    static final BigDecimal ONTARIO_FLAT_RATE_LIMIT =
            decimal(child(NON_PERIODIC_ONTARIO, "lowIncome"), "annualIncomeUpTo");

    // Ontario's Employer Health Tax: payroll/payroll-tax/on.json

    /** s. 2(2): (a) to $200,000 0.98%; (b) the Table to $400,000; (c) over it 1.95%. Each row's upper bound. */
    record EhtRate(BigDecimal upTo, BigDecimal rate) {}

    private static final JsonNode EHT_JSON = read("payroll/payroll-tax/on.json");

    static final List<EhtRate> EHT_RATES = loadEhtRates(EHT_JSON);

    static final BigDecimal EHT_TOP_RATE = loadEhtTopRate(EHT_JSON);

    /** s. 2.1(2) A(c), for 2020 to 2028. */
    static final BigDecimal EHT_EXEMPTION = decimal(EHT_JSON, "exemption");

    /** s. 2.1.1(1): the first five-year period A is adjusted for. */
    static final Year EHT_FIRST_ADJUSTED = Year.of(integer(child(EHT_JSON, "exemptionIndexing"), "from"));

    static final int EHT_INDEXING_PERIOD_YEARS = integer(child(EHT_JSON, "exemptionIndexing"), "periodYears");

    /** s. 2.1.1(4)'s Ontario CPI averaged over each complete 12-month period ending September 30. */
    static final Map<Integer, BigDecimal> ONTARIO_CPI_TO_SEPTEMBER = loadOntarioCpi(EHT_JSON);

    /** s. 2.1(7). */
    static final BigDecimal EHT_THRESHOLD = decimal(EHT_JSON, "exemptionPayrollLimit");

    /** s. 3(1) para. 2, (2)(a.1): monthly instalments for a year whose total Ontario remuneration exceeds it. */
    static final BigDecimal EHT_INSTALMENTS_OVER = decimal(EHT_JSON, "instalmentThreshold");

    // Remittances: payroll/remittances.json

    private static final JsonNode REMITTANCES_JSON = read("payroll/remittances.json");

    /** Reg. 108(1.4)(b)(i). */
    static final BigDecimal NEW_EMPLOYER_UNDER = decimal(REMITTANCES_JSON, "newEmployerMonthlyWithholdingBelow");

    static final BigDecimal QUARTERLY_UNDER = remitterThreshold(REMITTANCES_JSON, "QUARTERLY");

    static final BigDecimal THRESHOLD_1 = remitterThreshold(REMITTANCES_JSON, "REGULAR");

    static final BigDecimal THRESHOLD_2 = remitterThreshold(REMITTANCES_JSON, "ACCELERATED_THRESHOLD_1");

    // Holidays: holidays/{federal,on}.json

    /** Holiday rules loaded from {@code holidays/*.json}. */
    sealed interface HolidayRule {
        boolean matches(LocalDate date, int year, LocalDate easter);

        record Fixed(MonthDay day, boolean sundayMovesToMonday) implements HolidayRule {
            @Override
            public boolean matches(LocalDate date, int year, LocalDate easter) {
                LocalDate d = day.atYear(year);
                if (sundayMovesToMonday && d.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    return date.equals(d) || date.equals(d.plusDays(1));
                }
                return date.equals(d);
            }
        }

        record FromEaster(int days) implements HolidayRule {
            @Override
            public boolean matches(LocalDate date, int year, LocalDate easter) {
                return date.equals(easter.plusDays(days));
            }
        }

        record WeekdayBefore(MonthDay day, DayOfWeek weekday) implements HolidayRule {
            @Override
            public boolean matches(LocalDate date, int year, LocalDate easter) {
                LocalDate d = day.atYear(year).minusDays(1);
                while (d.getDayOfWeek() != weekday) {
                    d = d.minusDays(1);
                }
                return date.equals(d);
            }
        }

        record NthWeekday(int month, DayOfWeek weekday, int nth) implements HolidayRule {
            @Override
            public boolean matches(LocalDate date, int year, LocalDate easter) {
                LocalDate d = Year.of(year).atMonth(month).atDay(1);
                while (d.getDayOfWeek() != weekday) {
                    d = d.plusDays(1);
                }
                return date.equals(d.plusWeeks(nth - 1L));
            }
        }

        record AfterWeekend(MonthDay day, int days) implements HolidayRule {
            @Override
            public boolean matches(LocalDate date, int year, LocalDate easter) {
                LocalDate d = day.atYear(year);
                boolean weekend = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
                return weekend && date.equals(d.plusDays(days));
            }
        }
    }

    record HolidayCalendar(Set<DayOfWeek> weekly, List<HolidayRule> days) {
        boolean isHoliday(LocalDate date) {
            if (weekly.contains(date.getDayOfWeek())) {
                return true;
            }
            int year = date.getYear();
            LocalDate easter = easter(year);
            for (HolidayRule rule : days) {
                if (rule.matches(date, year, easter)) {
                    return true;
                }
            }
            return false;
        }
    }

    static final HolidayCalendar FEDERAL_HOLIDAYS = loadHolidays("holidays/federal.json");

    static final HolidayCalendar ONTARIO_HOLIDAYS = loadHolidays("holidays/on.json");

    /** Easter Sunday in the Gregorian calendar (the anonymous Gregorian computus). */
    static LocalDate easter(int year) {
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

    // Loaders

    private static NavigableMap<Year, CppYear> loadCpp() {
        NavigableMap<Year, CppYear> byYear = new TreeMap<>();
        Path dir = REFERENCE.resolve("cpp");
        for (Map.Entry<Year, Path> entry : yearFiles(dir).entrySet()) {
            JsonNode root = read(entry.getValue());
            JsonNode rates = child(root, "employeeRates");
            byYear.put(
                    entry.getKey(),
                    new CppYear(
                            decimal(root, "ympe"),
                            decimal(root, "ympeBeforeRounding"),
                            decimal(root, "yampe"),
                            decimal(rates, "baseRate"),
                            decimal(rates, "firstAdditionalRate"),
                            decimal(rates, "secondAdditionalRate"),
                            decimal(root, "basicExemption"),
                            decimal(root, "yampeFactor"),
                            integer(root, "contributionStartAge"),
                            integer(root, "contributionEndAge"),
                            decimal(root, "actualBaseContributionShare")));
        }
        return Collections.unmodifiableNavigableMap(byYear);
    }

    private static NavigableMap<Year, EiYear> loadEi() {
        NavigableMap<Year, EiYear> byYear = new TreeMap<>();
        Path dir = REFERENCE.resolve("ei");
        for (Map.Entry<Year, Path> entry : yearFiles(dir).entrySet()) {
            JsonNode root = read(entry.getValue());
            byYear.put(
                    entry.getKey(),
                    new EiYear(
                            decimal(root, "maxInsurableEarnings"),
                            decimal(root, "maxInsurableEarningsBeforeRounding"),
                            decimal(root, "employeeRate"),
                            decimal(root, "employerFactor"),
                            decimal(root, "premiumsRefundedEarnings")));
        }
        return Collections.unmodifiableNavigableMap(byYear);
    }

    private static NavigableMap<Year, FederalTaxYear> loadFederalTax() {
        NavigableMap<Year, FederalTaxYear> byYear = new TreeMap<>();
        Path dir = REFERENCE.resolve("tax/personal");
        for (Map.Entry<Year, Path> entry : yearDirectories(dir, "federal.json").entrySet()) {
            JsonNode root = read(entry.getValue());
            JsonNode brackets = child(root, "brackets");
            JsonNode unrounded = child(root, "unrounded");
            JsonNode unroundedBrackets = child(unrounded, "brackets");
            var thresholds = new ArrayList<BigDecimal>();
            var unroundedThresholds = new ArrayList<BigDecimal>();
            var thresholdIndexed = new ArrayList<Boolean>();
            var rates = new ArrayList<BigDecimal>();
            for (int i = 0; i < brackets.size(); i++) {
                JsonNode b = brackets.get(i);
                rates.add(decimal(b, "rate"));
                if (i > 0) {
                    BigDecimal published = decimal(b, "from");
                    thresholds.add(published);
                    thresholdIndexed.add(flag(b, "indexed"));
                    JsonNode ub = unroundedBrackets.get(i);
                    unroundedThresholds.add(ub != null && ub.has("from") ? decimal(ub, "from") : published);
                }
            }
            JsonNode credits = child(root, "credits");
            JsonNode basicPersonal = child(credits, "basicPersonal");
            JsonNode age = child(credits, "age");
            JsonNode unroundedCredits = child(unrounded, "credits");
            JsonNode unroundedBasic = child(unroundedCredits, "basicPersonal");
            JsonNode unroundedAge = child(unroundedCredits, "age");
            JsonNode minimumTax = child(root, "minimumTax");
            byYear.put(
                    entry.getKey(),
                    new FederalTaxYear(
                            List.copyOf(thresholds),
                            List.copyOf(unroundedThresholds),
                            List.copyOf(thresholdIndexed),
                            List.copyOf(rates),
                            decimal(basicPersonal, "max"),
                            decimal(unroundedBasic, "max"),
                            decimal(basicPersonal, "min"),
                            decimal(unroundedBasic, "min"),
                            decimal(credits, "canadaEmployment"),
                            decimal(unroundedCredits, "canadaEmployment"),
                            integer(age, "fromAge"),
                            decimal(age, "amount"),
                            decimal(unroundedAge, "amount"),
                            decimal(age, "incomeThreshold"),
                            decimal(unroundedAge, "incomeThreshold"),
                            decimal(age, "reductionRate"),
                            decimal(root, "northernResidentsIncomeRate"),
                            decimal(minimumTax, "taxRate"),
                            integer(minimumTax, "basicExemptionBracket"),
                            decimal(minimumTax, "deductionsDisallowedShare"),
                            decimal(minimumTax, "creditsAllowedShare")));
        }
        return Collections.unmodifiableNavigableMap(byYear);
    }

    private static NavigableMap<Year, OntarioTaxYear> loadOntarioTax() {
        NavigableMap<Year, OntarioTaxYear> byYear = new TreeMap<>();
        Path dir = REFERENCE.resolve("tax/personal");
        for (Map.Entry<Year, Path> entry : yearDirectories(dir, "on.json").entrySet()) {
            JsonNode root = read(entry.getValue());
            JsonNode brackets = child(root, "brackets");
            JsonNode unrounded = child(root, "unrounded");
            JsonNode unroundedBrackets = child(unrounded, "brackets");
            var thresholds = new ArrayList<BigDecimal>();
            var unroundedThresholds = new ArrayList<BigDecimal>();
            var thresholdIndexed = new ArrayList<Boolean>();
            var rates = new ArrayList<BigDecimal>();
            for (int i = 0; i < brackets.size(); i++) {
                JsonNode b = brackets.get(i);
                rates.add(decimal(b, "rate"));
                if (i > 0) {
                    BigDecimal published = decimal(b, "from");
                    thresholds.add(published);
                    thresholdIndexed.add(flag(b, "indexed"));
                    JsonNode ub = unroundedBrackets.get(i);
                    unroundedThresholds.add(ub != null && ub.has("from") ? decimal(ub, "from") : published);
                }
            }
            JsonNode credits = child(root, "credits");
            JsonNode basicPersonal = child(credits, "basicPersonal");
            JsonNode age = child(credits, "age");
            JsonNode surtaxTiers = child(child(root, "surtax"), "tiers");
            JsonNode reduction = child(root, "taxReduction");
            JsonNode healthTiers = child(child(root, "healthPremium"), "tiers");
            var healthSteps = new ArrayList<HealthPremiumStep>();
            for (JsonNode tier : healthTiers) {
                BigDecimal from = decimal(tier, "from");
                healthSteps.add(new HealthPremiumStep(
                        from, from, decimal(tier, "base"), decimal(tier, "rate"), decimal(tier, "cap")));
            }
            JsonNode lift = child(root, "lift");
            JsonNode unroundedCredits = child(unrounded, "credits");
            JsonNode unroundedBasic = child(unroundedCredits, "basicPersonal");
            JsonNode unroundedAge = child(unroundedCredits, "age");
            JsonNode unroundedSurtax = child(child(unrounded, "surtax"), "tiers");
            JsonNode unroundedReduction = child(unrounded, "taxReduction");
            byYear.put(
                    entry.getKey(),
                    new OntarioTaxYear(
                            List.copyOf(thresholds),
                            List.copyOf(unroundedThresholds),
                            List.copyOf(thresholdIndexed),
                            List.copyOf(rates),
                            decimal(basicPersonal, "amount"),
                            decimal(unroundedBasic, "amount"),
                            integer(age, "fromAge"),
                            decimal(age, "amount"),
                            decimal(unroundedAge, "amount"),
                            decimal(age, "incomeThreshold"),
                            decimal(unroundedAge, "incomeThreshold"),
                            decimal(age, "reductionRate"),
                            decimal(surtaxTiers.get(0), "onProvincialTaxOver"),
                            decimal(unroundedSurtax.get(0), "onProvincialTaxOver"),
                            decimal(surtaxTiers.get(1), "onProvincialTaxOver"),
                            decimal(unroundedSurtax.get(1), "onProvincialTaxOver"),
                            decimal(surtaxTiers.get(0), "rate"),
                            decimal(surtaxTiers.get(1), "rate"),
                            decimal(reduction, "basic"),
                            decimal(unroundedReduction, "basic"),
                            decimal(reduction, "perDependant"),
                            decimal(unroundedReduction, "perDependant"),
                            List.copyOf(healthSteps),
                            decimal(lift, "maximum"),
                            decimal(lift, "reductionRate"),
                            decimal(lift, "individualThreshold")));
        }
        return Collections.unmodifiableNavigableMap(byYear);
    }

    private static Map<PayPeriod, List<Ranges>> loadScheduleI(JsonNode root) {
        Map<PayPeriod, List<Ranges>> byPeriod = new EnumMap<>(PayPeriod.class);
        for (JsonNode entry : child(root, "payPeriods")) {
            PayPeriod period = switch (text(entry, "frequency")) {
                case "DAILY" -> PayPeriod.DAILY;
                case "WEEKLY" -> PayPeriod.WEEKLY;
                case "BIWEEKLY" -> PayPeriod.BI_WEEKLY;
                case "SEMI_MONTHLY" -> PayPeriod.SEMI_MONTHLY;
                case "MONTHLY" -> PayPeriod.MONTHLY_12;
                case "MONTHLY_FOR_TEN_MONTHS" -> PayPeriod.MONTHLY_10;
                case "QUADRI_WEEKLY" -> PayPeriod.FOUR_WEEK;
                case "TWENTY_TWO_A_YEAR" -> PayPeriod.PERIODS_22;
                default -> throw new IllegalStateException("Unknown Schedule I frequency: " + text(entry, "frequency"));
            };
            var list = new ArrayList<Ranges>();
            for (JsonNode r : child(entry, "ranges")) {
                list.add(new Ranges(decimal(r, "from"), decimal(r, "increment"), decimal(r, "upTo")));
            }
            byPeriod.put(period, List.copyOf(list));
        }
        return Collections.unmodifiableMap(byPeriod);
    }

    private static List<CreditRange> loadPersonalCreditRanges(JsonNode root) {
        var list = new ArrayList<CreditRange>();
        for (JsonNode c : child(root, "personalCredits")) {
            list.add(new CreditRange(decimal(c, "upTo"), decimal(c, "midpoint")));
        }
        return List.copyOf(list);
    }

    private static List<EhtRate> loadEhtRates(JsonNode root) {
        var list = new ArrayList<EhtRate>();
        for (JsonNode r : child(root, "rates")) {
            JsonNode upTo = r.get("upTo");
            if (upTo != null && !upTo.isNull()) {
                list.add(new EhtRate(upTo.decimalValue(), decimal(r, "rate")));
            }
        }
        return List.copyOf(list);
    }

    private static BigDecimal loadEhtTopRate(JsonNode root) {
        for (JsonNode r : child(root, "rates")) {
            JsonNode upTo = r.get("upTo");
            if (upTo == null || upTo.isNull()) {
                return decimal(r, "rate");
            }
        }
        throw new IllegalStateException("No top EHT rate in payroll/payroll-tax/on.json");
    }

    private static Map<Integer, BigDecimal> loadOntarioCpi(JsonNode root) {
        Map<YearMonth, BigDecimal> monthly = new HashMap<>();
        for (JsonNode entry : child(root, "consumerPriceIndex")) {
            monthly.put(YearMonth.parse(text(entry, "month")), decimal(entry, "indexFactor"));
        }
        Map<Integer, BigDecimal> toSeptember = new TreeMap<>();
        for (YearMonth ym : monthly.keySet()) {
            if (ym.getMonthValue() != 9) {
                continue;
            }
            BigDecimal sum = BigDecimal.ZERO;
            boolean complete = true;
            for (int k = 0; k < 12; k++) {
                BigDecimal value = monthly.get(ym.minusMonths(k));
                if (value == null) {
                    complete = false;
                    break;
                }
                sum = sum.add(value);
            }
            if (complete) {
                BigDecimal average = sum.divide(BigDecimal.valueOf(12), MathContext.DECIMAL64)
                        .setScale(3, RoundingMode.HALF_UP);
                toSeptember.put(ym.getYear(), average);
            }
        }
        return Collections.unmodifiableMap(toSeptember);
    }

    private static BigDecimal remitterThreshold(JsonNode root, String type) {
        for (JsonNode entry : child(root, "remitterTypes")) {
            if (type.equals(text(entry, "type"))) {
                return decimal(entry, "averageMonthlyWithholdingBelow");
            }
        }
        throw new IllegalStateException("Missing remitter type " + type + " in payroll/remittances.json");
    }

    private static HolidayCalendar loadHolidays(String relativePath) {
        JsonNode root = read(relativePath);
        Set<DayOfWeek> weekly = EnumSet.noneOf(DayOfWeek.class);
        for (JsonNode day : child(root, "weekly")) {
            weekly.add(DayOfWeek.valueOf(day.asString()));
        }
        var rules = new ArrayList<HolidayRule>();
        for (JsonNode entry : child(root, "days")) {
            JsonNode rule = child(entry, "rule");
            HolidayRule parsed = switch (text(rule, "_type")) {
                case "FIXED" ->
                    new HolidayRule.Fixed(MonthDay.parse(text(rule, "day")), flag(rule, "sundayMovesToMonday"));
                case "FROM_EASTER" -> new HolidayRule.FromEaster(integer(rule, "days"));
                case "WEEKDAY_BEFORE" ->
                    new HolidayRule.WeekdayBefore(
                            MonthDay.parse(text(rule, "day")), DayOfWeek.valueOf(text(rule, "weekday")));
                case "NTH_WEEKDAY" ->
                    new HolidayRule.NthWeekday(
                            integer(rule, "month"), DayOfWeek.valueOf(text(rule, "weekday")), integer(rule, "nth"));
                case "AFTER_WEEKEND" ->
                    new HolidayRule.AfterWeekend(MonthDay.parse(text(rule, "day")), integer(rule, "days"));
                default -> throw new IllegalStateException("Unknown holiday rule: " + text(rule, "_type"));
            };
            rules.add(parsed);
        }
        return new HolidayCalendar(Collections.unmodifiableSet(weekly), List.copyOf(rules));
    }

    private static NavigableMap<Year, Path> yearFiles(Path dir) {
        NavigableMap<Year, Path> found = new TreeMap<>();
        try (var stream = Files.list(dir)) {
            for (Path path : stream.toList()) {
                Matcher matcher = YEAR_FILE.matcher(path.getFileName().toString());
                if (matcher.matches() && Files.isRegularFile(path)) {
                    found.put(Year.parse(matcher.group(1)), path);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list year files in " + dir, e);
        }
        if (found.isEmpty()) {
            throw new IllegalStateException("No year files found in " + dir);
        }
        return found;
    }

    private static NavigableMap<Year, Path> yearDirectories(Path dir, String fileName) {
        NavigableMap<Year, Path> found = new TreeMap<>();
        try (var stream = Files.list(dir)) {
            for (Path path : stream.toList()) {
                Matcher matcher = YEAR_DIR.matcher(path.getFileName().toString());
                if (matcher.matches() && Files.isDirectory(path)) {
                    Path file = path.resolve(fileName);
                    if (Files.isRegularFile(file)) {
                        found.put(Year.parse(matcher.group(1)), file);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list year directories in " + dir, e);
        }
        if (found.isEmpty()) {
            throw new IllegalStateException("No year directories with " + fileName + " found in " + dir);
        }
        return found;
    }

    private static JsonNode read(String relativePath) {
        return read(REFERENCE.resolve(relativePath));
    }

    private static JsonNode read(Path path) {
        try {
            return JSON.readTree(Files.readString(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read reference file " + path, e);
        }
    }

    private static JsonNode child(JsonNode node, String field) {
        return Objects.requireNonNull(node.get(field), () -> "Missing field " + field);
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return child(node, field).decimalValue();
    }

    private static String text(JsonNode node, String field) {
        return child(node, field).asString();
    }

    private static int integer(JsonNode node, String field) {
        return child(node, field).intValue();
    }

    private static boolean flag(JsonNode node, String field) {
        return child(node, field).booleanValue();
    }

    private static <T> T lastValue(NavigableMap<Year, T> map) {
        return Objects.requireNonNull(map.lastEntry()).getValue();
    }
}
