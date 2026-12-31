package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

/**
 * Ontario's Guaranteed Annual Income System for a GIS recipient (reference/benefits/gis-supplement/<year>/on.json),
 * paid with it; its maximum after the latest published year from Ontario's CPI (on-consumer-price-index.json).
 */
@RequiredArgsConstructor
final class OntarioGains implements ProvincialGisSupplement {

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    /** s. 8(1)(b): "no payment shall be made under this clause where the amount of such payment is less than $5.00". */
    private static final Money SMALLEST_PAYMENT = Money.of(5);

    private final ByYear<OntarioGainsTables> tables;
    private final Undated<OntarioConsumerPriceIndex> consumerPriceIndex;
    private final ByYear<OasTables> oasTables;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(YearMonth month) {
        Year fiscal = fiscalYear(month);
        var used = tables.used(fiscal);
        return fiscal.isAfter(tables.latestYear()) ? used.plus(consumerPriceIndex.used()) : used;
    }

    @Override
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "3(1.1)(b)",
            name = "Monthly guaranteed annual income increment")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "1(1) \"income for the base calendar year\"",
            name = "Income for the base calendar year")
    public Money monthly(
            YearMonth month,
            ProvincialGisSupplement.Income counted,
            GisCase gisCase,
            boolean spouseReceivesSupplement,
            Money maximumPension,
            InflationIndex inflation) {
        var gains = tables.forYear(fiscalYear(month));
        // OAS Act s. 2's income for the base calendar year, or the estimate s. 6 deems it: an OAS Act s. 14 statement
        // replaces it only as Ontario's, on Ontario's terms.
        WorkingMoney income = counted.provincial();
        // s. 2(4): (a) own income, (b) a couple's with the spouse on GAINS, (c) a couple's over 12 × the maximum
        // pension with a spouse with no GAINS, pension or GIS, or on the Allowance. For a spouse with a pension and no
        // GAINS it has no words, so no amount is determined.
        Optional<Money> reducedBy = switch (gisCase) {
            case GisCase.Single _ -> Optional.of(reduction(gains, income, gains.getSingleIncomeStep()));
            case GisCase.SpousePensioner _ ->
                spouseReceivesSupplement
                        ? Optional.of(reduction(gains, income, gains.getCoupleIncomeStep()))
                        : Optional.empty();
            case GisCase.SpouseNotPensioner _, GisCase.SpouseOnAllowance _ ->
                Optional.of(reduction(
                        gains, income.minus(maximumPension.times(12).toWorking()), gains.getCoupleIncomeStep()));
        };
        if (reducedBy.isEmpty()) {
            return Money.ZERO;
        }
        Money monthly = maximumMonthly(month, inflation).minus(reducedBy.get()).atLeastZero();
        return monthly.isPositive() ? monthly.max(gains.getMinimumMonthly()) : Money.ZERO;
    }

    /**
     * Ontario's statement (s. 6), filed on its own or taken from the OAS Act's (s. 7(2): a statement or income estimate
     * given under that Act may be treated as given under this one; Reg. 874 s. 10(2): whenever it was given), the
     * increment paid on the income it shows (s. 8(1)).
     */
    @Override
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "7(2)",
            name = "Statements under the Old Age Security Act")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_REGULATION,
            section = "10(2)",
            name = "Statements under the Old Age Security Act whenever given")
    @Statute(act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT, section = "8(1)", name = "Increment on the shown income")
    public Optional<InPlace> estimate(BenefitYear fiscal, GisRequest.ProvincialEstimatedIncome statement) {
        return OntarioStatementOfEstimatedIncome.in(fiscal, statement);
    }

    /**
     * Ontario's Act s. 2(1)(b): paid to one who "is actually resident in Ontario", read at the month's start, as the OAS
     * Act reads a quarter's status the day before it (s. 12(1)(b)).
     */
    @Override
    public LocalDate residenceDay(YearMonth month) {
        return month.atDay(1);
    }

    /** s. 6(2) to (5)'s statement, filed on its own. */
    @Override
    public Optional<GisRequest.ProvincialEstimatedIncome> statement(
            BenefitYear fiscal,
            GisRequest.EstimatedIncome.Event event,
            YearMonth month,
            Function<Year, Optional<EstimatedYear>> years) {
        return OntarioStatementOfEstimatedIncome.filed(
                        fiscal,
                        event,
                        month,
                        years,
                        y -> oasTables.forYear(y).getGis().getUnusedDividendTaxCreditFactor())
                .map(GisRequest.ProvincialEstimatedIncome.class::cast);
    }

    /**
     * s. 8(1), for each fiscal year the months fall in ("the increment paid to the applicant for months in that
     * fiscal year"), on the applicant's own income on their own statement (s. 6): where the actual income exceeds the
     * shown, the excess increment "may be deducted and retained out of any subsequent payments" ((a): no manner is
     * prescribed, Reg. 874 s. 8 being revoked, so out of each payment after until recovered), in a fiscal year only
     * for months of it or the one before (s. 8(2)), so the next fiscal year's last month is the last a deduction may
     * begin in, but once an amount has been "deducted and retained" the excess may be deducted "out of any payment of
     * increment made to the beneficiary after" (s. 8(2)(b)); where the shown exceeds the actual, the shortfall "shall
     * be paid", but not under $5 ((b)). Each clause only its own direction's difference. Nothing is recovered from one
     * who has died: (a) deducts only out of "subsequent payments of such increment", which ceases "with the payment for
     * the month in which the beneficiary dies" (s. 5(2)).
     */
    @Override
    @Statute(act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT, section = "8(1)", name = "Increment on the shown income")
    @Statute(act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT, section = "8(2)", name = "Limitation")
    @Statute(act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT, section = "5(2)", name = "Continuation of payments")
    public List<Adjustment> adjustments(
            Map<YearMonth, Money> paid, Map<YearMonth, Money> onActual, ActualIncome actual) {
        var shown = new TreeMap<BenefitYear, Money>(Comparator.comparing(BenefitYear::startYear));
        var corrected = new TreeMap<BenefitYear, Money>(Comparator.comparing(BenefitYear::startYear));
        paid.forEach((month, amount) -> shown.merge(fiscalYearOf(month), amount, Money::plus));
        onActual.forEach((month, amount) -> corrected.merge(fiscalYearOf(month), amount, Money::plus));
        return shown.entrySet().stream()
                .map(e ->
                        adjustment(e.getKey(), e.getValue(), corrected.getOrDefault(e.getKey(), e.getValue()), actual))
                .toList();
    }

    private Adjustment adjustment(BenefitYear fiscal, Money paid, Money onActual, ActualIncome actual) {
        Money shortfall = onActual.minus(paid);
        var adjustment = Adjustment.builder()
                .payment(Money.ZERO)
                .recovery(Money.ZERO)
                .firstDeductionBy(fiscal.next().firstMonth().plusMonths(11));
        if (actual == ActualIncome.BELOW_SHOWN && !shortfall.isLessThan(SMALLEST_PAYMENT)) {
            adjustment.payment(shortfall);
        } else if (actual == ActualIncome.ABOVE_SHOWN && shortfall.isNegative()) {
            adjustment.recovery(shortfall.negate());
        }
        return adjustment.build();
    }

    /** s. 8(2)(b): "may be deducted ... out of any payment of increment made to the beneficiary after" one. */
    @Override
    @Statute(act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT, section = "8(2)", name = "Limitation")
    public boolean recoveryContinuesOnceBegun() {
        return true;
    }

    @Override
    public Money maximumMonthly(YearMonth month, InflationIndex inflation) {
        Year fiscal = fiscalYear(month);
        if (!fiscal.isAfter(tables.latestYear())) {
            return tables.forYear(fiscal).getMaximumMonthly();
        }
        return cache(inflation).computeIfAbsent(fiscal, y -> adjusted(y, inflation));
    }

    /**
     * s. 1.1(3) to (6), each fiscal year from the latest published: none where the index is at or below the last
     * adjusted year's ((5)); else the last maximum × (1 + the change to the cost of living, (A / B) - 1 to the
     * thousandth), rounded up to the dollar, where the change is positive, B the year before's index (s. 1.1(1)), or
     * the last adjusted year's after a year (5) stopped ((6)).
     */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "1.1(3)",
            name = "Adjustment of the maximum increment")
    private Money adjusted(Year fiscal, InflationIndex inflation) {
        Year published = tables.latestYear();
        var indexing = tables.latest().getIndexing();
        Money maximum = tables.latest().getMaximumMonthly();
        Factor lastAdjusted = costOfLivingIndex(published, inflation);
        Factor yearBefore = lastAdjusted;
        boolean stoppedBySubsectionFive = false;
        for (Year year = published.plusYears(1); !year.isAfter(fiscal); year = year.plusYears(1)) {
            Factor index = costOfLivingIndex(year, inflation);
            if (index.compareTo(lastAdjusted) <= 0) {
                stoppedBySubsectionFive = true;
            } else {
                Factor b = stoppedBySubsectionFive ? lastAdjusted : yearBefore;
                Factor ratio = indexing.yearlyFactor(index.dividedBy(b));
                if (ratio.compareTo(Factor.ONE) > 0) {
                    maximum = indexing.round(maximum.times(ratio));
                    lastAdjusted = index;
                    stoppedBySubsectionFive = false;
                }
            }
            yearBefore = index;
        }
        return maximum;
    }

    /**
     * s. 1.1(1) "cost of living index": the average of Ontario's CPI for the 12 months to September 30 of the fiscal
     * year before.
     */
    @Statute(act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT, section = "1.1(1)", name = "Cost of living index")
    private Factor costOfLivingIndex(Year fiscal, InflationIndex inflation) {
        YearMonth first = fiscal.minusYears(2).atMonth(10);
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = 0; m < 12; m++) {
            sum = sum.add(consumerPriceIndex
                    .file()
                    .month(first.plusMonths(m), inflation)
                    .value());
        }
        return Factor.of(sum.divide(TWELVE, MC));
    }

    private Map<Year, Money> cache(InflationIndex index) {
        return index.tables().of(this, ConcurrentHashMap::new);
    }

    private static Money reduction(OntarioGainsTables gains, WorkingMoney income, Money step) {
        return gains.getReduction()
                .proRata(income.atLeastZero().toMoney(step, RoundingMode.FLOOR), step)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** s. 1(1) "fiscal year" (c): the 12 months from July. */
    private static BenefitYear fiscalYearOf(YearMonth month) {
        return BenefitYear.of(month);
    }

    /**
     * s. 1(1) "fiscal year" (c): the 12 months from July, named by the year it starts.
     */
    private static Year fiscalYear(YearMonth month) {
        return BenefitYear.of(month).startYear();
    }
}
