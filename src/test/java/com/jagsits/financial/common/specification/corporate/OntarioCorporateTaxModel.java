package com.jagsits.financial.common.specification.corporate;

import static com.jagsits.financial.common.specification.corporate.Amounts.MC;
import static com.jagsits.financial.common.specification.corporate.Amounts.excess;
import static com.jagsits.financial.common.specification.corporate.Amounts.least;
import static com.jagsits.financial.common.specification.corporate.Amounts.nil;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import lombok.Builder;

/**
 * Ontario's corporate income tax for a Canadian-controlled private corporation: the basic income tax (Taxation Act,
 * 2007 s. 29) and the Ontario small business deduction (s. 31), worked from the law independently of the engine, as
 * stored in src/test/resources/law (on-taxation-act-2026-07-01.txt, including s. 1(5) — Part XVII of the Federal Act
 * applies for the Act's purposes, so its s. 257 makes a formula's negative result nil — and s. 26(2) for the Ontario
 * domestic factor) and src/test/resources/forms (Schedule 500's 23 and 26 editions).
 *
 * <p>Facts the case can't express, so the model assumes them: that the corporation had a permanent establishment in
 * Ontario; that none of its associates failed to file an agreement (s. 31(5.2), (5.3): the Minister's allocation);
 * and no adjusted Crown royalties or
 * resource allowance (s. 26(1) "adjusted taxable income"). Its one credit is the foreign tax credit (s. 34, Schedule 21's
 * Part 9, as stored in src/test/resources/forms, read 2026-11-22); no other tax credit, minimum tax or credit union
 * reduction (Schedule 500's Part 4) is modelled.
 */
public final class OntarioCorporateTaxModel implements ProvincialCorporateTaxModel {

    /** s. 31(5). */
    private static final BigDecimal ONTARIO_BUSINESS_LIMIT =
            CorporateReferenceData.ontario().businessLimit();

    /** s. 31(5.4)(b): a year shorter than 51 weeks. */
    private static final long SHORT_YEAR_DAYS = 51 * 7;

    private static final BigDecimal DAYS_IN_A_YEAR = BigDecimal.valueOf(365);

    private static final BigDecimal TAXABLE_CAPITAL_RATE = CorporateTaxLaw.CAPITAL_RATE;

    private static final BigDecimal TAXABLE_CAPITAL_FLOOR = CorporateTaxLaw.CAPITAL_THRESHOLD;

    /** s. 31(5.5.1)'s divisor, and s. 31(5.5)'s for a year that began before April 7, 2022. */
    private static final BigDecimal REDUCTION_DIVISOR = CorporateTaxLaw.CAPITAL_DIVISOR;

    private static final BigDecimal EARLIER_REDUCTION_DIVISOR = new BigDecimal("11250");

    private static final LocalDate REDUCTION_CHANGE = LocalDate.parse("2022-04-07");

    /** s. 31(5.5)'s C: the days after May 1, 2014. */
    private static final LocalDate EARLIER_REDUCTION_START = LocalDate.parse("2014-05-02");

    /** s. 31(4)(e) and (f): Schedule 500's 26 edition splits the deduction at this day (lines 2M and 2N). */
    private static final LocalDate RATE_CHANGE =
            CorporateReferenceData.ontario().smallBusinessDeductionSplit();

    /** A rate from its first day, to the day before the next one's. */
    @Builder(toBuilder = true)
    public record Rate(LocalDate from, BigDecimal rate) {}

    /** s. 29(2): historical statutory rates before stored reference years, then each stored year's {@code on.json}. */
    private static final List<Rate> BASIC_RATES = loadBasicRates();

    /** s. 31(4): historical statutory rates before stored reference years, then each stored year's {@code on.json}. */
    private static final List<Rate> SMALL_BUSINESS_RATES = loadSmallBusinessRates();

    private static List<Rate> loadBasicRates() {
        var rates = new ArrayList<>(
                List.of(rate(LocalDate.MIN, "0.14"), rate("2010-07-01", "0.12"), rate("2011-07-01", "0.115")));
        for (var entry : CorporateReferenceData.ontarioByYear().entrySet()) {
            appendIfChanged(
                    rates, Year.of(entry.getKey()).atDay(1), entry.getValue().generalRate());
        }
        return List.copyOf(rates);
    }

    private static List<Rate> loadSmallBusinessRates() {
        var byFrom = new TreeMap<LocalDate, BigDecimal>();
        byFrom.put(LocalDate.MIN, new BigDecimal("0.085"));
        byFrom.put(LocalDate.parse("2010-07-01"), new BigDecimal("0.075"));
        byFrom.put(LocalDate.parse("2011-07-01"), new BigDecimal("0.07"));
        byFrom.put(LocalDate.parse("2018-01-01"), new BigDecimal("0.08"));
        byFrom.put(LocalDate.parse("2020-01-01"), new BigDecimal("0.083"));
        for (var on : CorporateReferenceData.ontarioByYear().values()) {
            for (Rate sb : on.smallBusinessRate()) {
                byFrom.put(sb.from(), on.generalRate().subtract(sb.rate()));
            }
        }
        var rates = new ArrayList<Rate>();
        byFrom.forEach((from, rate) -> appendIfChanged(rates, from, rate));
        return List.copyOf(rates);
    }

    private static void appendIfChanged(List<Rate> rates, LocalDate from, BigDecimal rate) {
        if (rates.isEmpty() || rates.getLast().rate().compareTo(rate) != 0) {
            rates.add(Rate.builder().from(from).rate(rate).build());
        }
    }

    /**
     * Schedule 500's 26-edition lines, each amount written in dollars ({@link Amounts#line}; its rates and the Ontario
     * domestic factor as decimals). 2M and 2N are the deduction for the year's days before July 1, 2026
     * and after June 30, each at whatever s. 31(4) rate its days have; the 23 edition's 2O is their sum, 2N nil.
     */
    @Form("SCHEDULE_500")
    @Builder(toBuilder = true)
    public record OntarioLines(
            @Line("1A") BigDecimal ontarioTaxableIncome,
            @Line("1B") BigDecimal basicRate,
            @Line("1C") BigDecimal basicTax,
            @Line("2C") BigDecimal businessLimit,
            @Line("2E") BigDecimal taxableCapitalReduction,
            @Line("2G") BigDecimal ontarioBusinessLimit,
            @Line("2H") BigDecimal leastAmount,
            @Line("2I") BigDecimal ontarioDomesticFactor,
            @Line("2L") BigDecimal ontarioSmallBusinessIncome,
            @Line("2M") BigDecimal deductionBeforeJuly2026,
            @Line("2N") BigDecimal deductionAfterJune2026,
            @Line("2O") BigDecimal smallBusinessDeduction,
            BigDecimal foreignTaxCredit)
            implements Lines {

        @Override
        public Record schedule5() {
            return new OntarioSchedule5(basicTax, smallBusinessDeduction, foreignTaxCredit, tax());
        }
    }

    /**
     * Schedule 5's Ontario lines: 270 the basic income tax (Schedule 500's 1C), 402 the small business deduction (its
     * 2O), 408 the foreign tax credit (from Schedule 21), and 290 the net Ontario tax payable, the province's tax.
     */
    @Form("SCHEDULE_5")
    public record OntarioSchedule5(
            @Line("270") BigDecimal basicTax,
            @Line("402") BigDecimal smallBusinessDeduction,
            @Line("408") BigDecimal foreignTaxCredit,
            @Line("290") BigDecimal netTax) {}

    @Override
    public String province() {
        return "ON";
    }

    /** Taxation Act, 2007 s. 116(4): with a collection agreement, Ontario uses the corresponding federal method. */
    @Override
    public boolean requiresFederalInstalmentOption() {
        return true;
    }

    @Override
    public OntarioLines of(Case c) {
        BigDecimal ontarioTaxableIncome = Amounts.line(nil(c.provincialTaxableIncome()));
        BigDecimal basicRate = rateOver(BASIC_RATES, c.yearStart(), c.yearEnd(), c.days());
        BigDecimal allocated = businessLimit(c);
        BigDecimal reduction = taxableCapitalReduction(c, allocated);
        BigDecimal limit = Amounts.line(ontarioBusinessLimit(c));
        BigDecimal least =
                least(Amounts.line(c.activeBusinessIncome()), Amounts.line(c.taxableIncomeForSmallBusiness()), limit);
        BigDecimal factor = ontarioDomesticFactor(c);
        BigDecimal income = Amounts.line(nil(least.multiply(factor).min(ontarioTaxableIncome)));
        BigDecimal before = Amounts.line(
                income.multiply(rateOver(SMALL_BUSINESS_RATES, c.yearStart(), lastDayBefore(c), c.days())));
        BigDecimal after =
                Amounts.line(income.multiply(rateOver(SMALL_BUSINESS_RATES, firstDayFrom(c), c.yearEnd(), c.days())));
        return OntarioLines.builder()
                .ontarioTaxableIncome(ontarioTaxableIncome)
                .basicRate(basicRate)
                .basicTax(Amounts.line(ontarioTaxableIncome.multiply(basicRate)))
                .businessLimit(allocated)
                .taxableCapitalReduction(reduction)
                .ontarioBusinessLimit(limit)
                .leastAmount(least)
                .ontarioDomesticFactor(factor)
                .ontarioSmallBusinessIncome(income)
                .deductionBeforeJuly2026(before)
                .deductionAfterJune2026(after)
                .smallBusinessDeduction(before.add(after))
                .foreignTaxCredit(foreignTaxCredit(c, basicRate))
                .build();
    }

    /**
     * s. 34(1): the lesser of (2)'s amount, the Ontario domestic factor times the tax paid past what s. 126(1) of the
     * Federal Act allows ("the amount deductible", B: Schedule 21's 9D, column 1I, not line 632's claim), and (3)'s, the
     * foreign investment income times the basic rate of tax and the Ontario allocation factor; each a line of Schedule
     * 21's Part 9, in dollars (9E, 9F, 9H, 9I, 9J). Both factors are one: all the taxable income is earned in Ontario,
     * and with none, s. 26(2) and s. 1's "Ontario allocation factor" take it as $1,000, also all Ontario's. Reading: the
     * "foreign investment income" C is the source's income net of the s. 20(12) deduction (s. 34(5): "income from
     * sources"), Schedule 21's 9G (column 1B).
     */
    private static BigDecimal foreignTaxCredit(Case c, BigDecimal basicRate) {
        BigDecimal available = Amounts.line(excess(c.foreignTaxAvailable(), c.federalForeignTaxCreditDeductible()));
        BigDecimal limit = Amounts.line(Amounts.line(c.netForeignIncome()).multiply(basicRate));
        return c.foreignTaxAvailable().signum() == 0 ? BigDecimal.ZERO : available.min(limit);
    }

    /**
     * s. 31(5) to (5.6), as Schedule 500's 2C to 2G write them, in their order: the limit for the year's days (2C,
     * (5.4)(b)) in dollars, as line 410 is; the reduction (2E, (5.5.1)) on it; then what it assigns under ITA s.
     * 125(3.2) (2F, line 515) taken off ((5.6)). Which limit (5.5.1)'s A, "the corporation's business limit" but for
     * the subsection, is (the federal or the Ontario one) is unsettled: the model takes 2C, as the form has it. s.
     * 31(1)'s condition
     * needs no test of its own: with no federal deduction possible, s. 125(1)(a) or (b) is nil, and so the least.
     */
    public static BigDecimal ontarioBusinessLimit(Case c) {
        BigDecimal limit = businessLimit(c);
        return excess(limit.subtract(taxableCapitalReduction(c, limit)), c.businessLimitAssigned());
    }

    /** 2C: s. 31(5) to (5.4), in dollars as line 410 is. */
    private static BigDecimal businessLimit(Case c) {
        return Amounts.line(shortYear(c, shared(c)));
    }

    /**
     * s. 31(5), (5.1), and (5.4)(a): a later year ending in the calendar year has the lesser of its Ontario business
     * limit under (5.1) for the first such year, $500,000 by the percentage that year's agreement assigned it, and for
     * this one.
     */
    private static BigDecimal shared(Case c) {
        if (!c.associated()) {
            return ONTARIO_BUSINESS_LIMIT;
        }
        BigDecimal share = c.agreementShare();
        BigDecimal limit = share == null || c.agreementTotal().compareTo(BigDecimal.ONE) > 0
                ? BigDecimal.ZERO
                : ONTARIO_BUSINESS_LIMIT.multiply(share);
        BigDecimal first = c.firstYearShare();
        return first == null ? limit : limit.min(ONTARIO_BUSINESS_LIMIT.multiply(first));
    }

    private static BigDecimal shortYear(Case c, BigDecimal limit) {
        return c.days() < SHORT_YEAR_DAYS
                ? limit.multiply(BigDecimal.valueOf(c.days())).divide(DAYS_IN_A_YEAR, MC)
                : limit;
    }

    /**
     * s. 31(5.5.1), or (5.5) for a year that began before April 7, 2022: B nil at least (s. 257), as the T2 writes it at
     * line 415 in dollars, which Schedule 500 reads (2D); the reduction its 2E, in dollars.
     */
    private static BigDecimal taxableCapitalReduction(Case c, BigDecimal limit) {
        BigDecimal b =
                Amounts.line(nil(TAXABLE_CAPITAL_RATE.multiply(taxableCapital(c).subtract(TAXABLE_CAPITAL_FLOOR))));
        if (!c.yearStart().isBefore(REDUCTION_CHANGE)) {
            return Amounts.line(limit.multiply(b).divide(REDUCTION_DIVISOR, MC));
        }
        long daysAfter = daysBetween(later(c.yearStart(), EARLIER_REDUCTION_START), c.yearEnd());
        return Amounts.line(limit.multiply(b)
                .divide(EARLIER_REDUCTION_DIVISOR, MC)
                .multiply(BigDecimal.valueOf(daysAfter))
                .divide(BigDecimal.valueOf(c.days()), MC));
    }

    /** s. 31(5.5.1)'s D, (a) to (c). */
    public static BigDecimal taxableCapital(Case c) {
        if (c.associated()) {
            return c.taxableCapitalLastYear().add(c.associatesTaxableCapital());
        }
        return c.associatedLastYear() ? c.taxableCapital() : c.taxableCapitalLastYear();
    }

    /**
     * s. 26(2): with taxable income nil or less, (b)'s A and B are those of a taxable income of $1,000, all of it
     * Ontario's as the case's is: one.
     */
    private static BigDecimal ontarioDomesticFactor(Case c) {
        if (c.taxableIncomeInProvinces().signum() <= 0) {
            return BigDecimal.ONE;
        }
        return c.provincialTaxableIncome().divide(c.taxableIncomeInProvinces(), MC);
    }

    /** Each rate times its days from {@code from} to {@code to}, over the year's days. */
    public static BigDecimal rateOver(List<Rate> rates, LocalDate from, LocalDate to, long yearDays) {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < rates.size(); i++) {
            LocalDate start = later(rates.get(i).from(), from);
            LocalDate end =
                    i + 1 < rates.size() ? earlier(rates.get(i + 1).from().minusDays(1), to) : to;
            total = total.add(rates.get(i).rate().multiply(BigDecimal.valueOf(daysBetween(start, end))));
        }
        return total.divide(BigDecimal.valueOf(yearDays), MC);
    }

    private static LocalDate lastDayBefore(Case c) {
        return earlier(RATE_CHANGE.minusDays(1), c.yearEnd());
    }

    private static LocalDate firstDayFrom(Case c) {
        return later(RATE_CHANGE, c.yearStart());
    }

    /** Days from {@code start} to {@code end}, both counted; none when {@code end} is before {@code start}. */
    private static long daysBetween(LocalDate start, LocalDate end) {
        return Math.max(0, ChronoUnit.DAYS.between(start, end) + 1);
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static Rate rate(String from, String rate) {
        return rate(LocalDate.parse(from), rate);
    }

    private static Rate rate(LocalDate from, String rate) {
        return Rate.builder().from(from).rate(new BigDecimal(rate)).build();
    }
}
