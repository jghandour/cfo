package com.jagsits.financial.common.specification.corporate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.function.IntFunction;

/**
 * The figures the T2's rules use, read from {@code src/main/resources/reference/tax/corporate/} and {@code losses.json}
 * for published years and typed from the Income Tax Act for historical transitional rates.
 */
public final class CorporateTaxLaw {

    private static final CorporateReferenceData.FederalYear FEDERAL = CorporateReferenceData.federal();

    /** s. 38(a), (b). */
    public static final BigDecimal INCLUSION_RATE = BigDecimal.ONE.subtract(FEDERAL.capitalGainsNonTaxableShare());

    /** s. 67.1(1). */
    public static final BigDecimal MEALS_DEDUCTIBLE = FEDERAL.mealsAndEntertainmentDeductibleShare();

    /** s. 67.1(1.1), "specified percentage" (e): an amount paid after 2010. */
    public static final BigDecimal LONG_HAUL_MEALS_DEDUCTIBLE = FEDERAL.longHaulTruckDriverMealsDeductibleShare();

    /** s. 110.1(1)(a): 0.75A. */
    public static final BigDecimal GIFTS_INCOME_SHARE = FEDERAL.donationsNetIncomeLimitShare();

    /** s. 110.1(1)(a): a gift of the year or the five preceding. */
    public static final int GIFT_YEARS = FEDERAL.donationsCarryForwardYears();

    /** s. 111(1)(a): a non-capital loss of the 20 preceding years. */
    public static final int NON_CAPITAL_LOSS_YEARS = 20;

    /**
     * s. 111(1)(a) for the non-capital loss of the loss year ending on {@code lossYearEnd}: the taxation years after it
     * the loss is deductible in. 20 for a loss that arises "in the 2006 and subsequent taxation years" (S.C. 2006, c. 4,
     * s. 57(4)), a corporation's 2006 taxation year the one ending in 2006 (s. 249(1.1), the amending Act read as part
     * of the Act, Interpretation Act s. 42(3)); 10 for one that arises "in taxation years that end after March 22, 2004"
     * (S.C. 2005, c. 19, s. 20(3)); before, 7 (the paragraph those Acts replaced: s. 20(2) and (3) of the 2005 Act turn
     * s. 111(8) "net capital loss" C's "seventh preceding taxation year" to "tenth"). Read 2026-12-11 (src/test/resources/law,
     * budget-implementation-act-2004-no-2 and -2006).
     */
    public static int nonCapitalLossYears(LocalDate lossYearEnd) {
        if (lossYearEnd.isBefore(TEN_YEAR_LOSSES)) {
            return 7;
        }
        return lossYearEnd.getYear() < TWENTY_YEAR_LOSSES ? 10 : NON_CAPITAL_LOSS_YEARS;
    }

    /** S.C. 2005, c. 19, s. 20(3): taxation years that end after March 22, 2004. */
    private static final LocalDate TEN_YEAR_LOSSES = LocalDate.parse("2004-03-23");

    /** S.C. 2006, c. 4, s. 57(4): the 2006 and subsequent taxation years. */
    private static final int TWENTY_YEAR_LOSSES =
            CorporateReferenceData.losses().nonCapitalLossTwentyYearsFrom();

    /** s. 111(1)(a), (b): the 3 years following the loss year, so 3 back. */
    public static final int CARRY_BACK_YEARS = 3;

    /** s. 123(1)(a). */
    public static final BigDecimal BASIC_RATE = FEDERAL.partIRate();

    /** s. 123.5. */
    public static final BigDecimal PERSONAL_SERVICES_RATE = FEDERAL.personalServicesRate();

    /** s. 123.3: 10 2/3%. */
    public static final Amounts.Fraction REFUNDABLE_RATE = FEDERAL.additionalRefundableTaxRate();

    /** s. 124(1). */
    public static final BigDecimal ABATEMENT_RATE = FEDERAL.abatementRate();

    /**
     * s. 125(1)(b)(i): 100/28 of the credit, divided by 28 last so that a credit of 28% of an amount gives the amount
     * exactly (a factor rounded to 34 digits left a residue of 1E-30 of line 405, and a deduction of 1.9E-31 claimed).
     */
    public static BigDecimal foreignTaxCreditGrossedUp(BigDecimal credit) {
        return Amounts.ratio(credit.multiply(BigDecimal.valueOf(100)), BigDecimal.valueOf(28));
    }

    /** s. 125(2), (3)(a). */
    public static final BigDecimal BUSINESS_LIMIT = FEDERAL.businessLimit();

    /** s. 125(5)(b): a year of less than 51 weeks is prorated over 365 days. */
    public static final int FULL_YEAR_DAYS = 51 * 7;

    public static final BigDecimal DAYS_IN_YEAR = BigDecimal.valueOf(365);

    /** s. 125(5.1)(a): A × B ÷ $90,000, B = 0.225% × (C - $10 million). */
    public static final BigDecimal CAPITAL_DIVISOR = FEDERAL.taxableCapitalDivisor();

    public static final BigDecimal CAPITAL_RATE = FEDERAL.largeCorporationRate();

    public static final BigDecimal CAPITAL_THRESHOLD = FEDERAL.taxableCapitalFrom();

    /** s. 125(5.1)(b): D/$500,000 × 5(E - $50,000). */
    public static final BigDecimal PASSIVE_DIVISOR = FEDERAL.passiveIncomeBusinessLimitBase();

    public static final BigDecimal PASSIVE_MULTIPLE = FEDERAL.passiveIncomeReductionFactor();

    public static final BigDecimal PASSIVE_THRESHOLD = FEDERAL.passiveIncomeThreshold();

    private static final MonthDay YEAR_END = MonthDay.parse("--12-31");

    private CorporateTaxLaw() {}

    /** s. 125(1.1): each rate in proportion to the year's days in its period. */
    public static BigDecimal smallBusinessDeductionRate(LocalDate start, LocalDate end) {
        return byDays(start, end, year -> {
            if (year < 2018) {
                return new BigDecimal("0.175");
            }
            return year == 2018
                    ? new BigDecimal("0.18")
                    : CorporateReferenceData.federal(year).smallBusinessDeductionRate();
        });
    }

    /** s. 123.4(1) "general rate reduction percentage". */
    public static BigDecimal generalRateReduction(LocalDate start, LocalDate end) {
        return byDays(start, end, year -> switch (year) {
            case 2008 -> new BigDecimal("0.085");
            case 2009 -> new BigDecimal("0.09");
            case 2010 -> new BigDecimal("0.10");
            case 2011 -> new BigDecimal("0.115");
            default ->
                year < 2008
                        ? new BigDecimal("0.07")
                        : CorporateReferenceData.federal(year).generalReductionRate();
        });
    }

    /** The year's days, the first and the last included. */
    public static long days(LocalDate start, LocalDate end) {
        return ChronoUnit.DAYS.between(start, end) + 1;
    }

    private static BigDecimal byDays(LocalDate start, LocalDate end, IntFunction<BigDecimal> rateInYear) {
        BigDecimal weighted = BigDecimal.ZERO;
        for (int year = start.getYear(); year <= end.getYear(); year++) {
            LocalDate from = year == start.getYear() ? start : Year.of(year).atDay(1);
            LocalDate to = year == end.getYear() ? end : YEAR_END.atYear(year);
            weighted = weighted.add(rateInYear.apply(year).multiply(BigDecimal.valueOf(days(from, to))));
        }
        return Amounts.ratio(weighted, BigDecimal.valueOf(days(start, end)));
    }
}
