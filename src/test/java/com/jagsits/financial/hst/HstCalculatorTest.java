package com.jagsits.financial.hst;

import static com.jagsits.financial.hst.HstTestUtils.YEAR_START;
import static com.jagsits.financial.hst.HstTestUtils.compare;
import static com.jagsits.financial.hst.HstTestUtils.due;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The HST calculator's rules, each at a case worked by hand from Ontario's figures: 13% (ETA s. 165); the quick
 * method's 8.8% for services and 4.4% for goods, its 1% credit on the first $30,000 and its $400,000 limit (Streamlined
 * Accounting (GST/HST) Regulations s. 15 to 17); the reporting periods' $1,500,000 and $6,000,000 (ETA s. 245, 248,
 * 249) and the annual filer's instalments, a quarter of the base once it reaches $3,000 (s. 237).
 */
class HstCalculatorTest implements WithAssertions {

    private static final String OVER_LIMIT = "Revenue including HST (with associated businesses) %s is over $400,000.";

    /** $120,000 of sales and $12,000 of running costs: a quarterly filer, each method open to it. */
    private static HstRequest.HstRequestBuilder year() {
        return HstRequest.builder().sales(Money.of(120_000)).taxableExpenses(Money.of(12_000));
    }

    /** The same year by its months, a twelfth each. */
    private static HstRequest.HstRequestBuilder yearByMonths() {
        return year().months(months(m -> m));
    }

    private static List<HstRequest.Month> months(UnaryOperator<HstRequest.Month.MonthBuilder> each) {
        return IntStream.range(0, 12)
                .mapToObj(_ -> each.apply(HstRequest.Month.builder()
                                .sales(Money.of(10_000))
                                .taxableExpenses(Money.of(1_000)))
                        .build())
                .toList();
    }

    private static HstComparison.Gst34 gst34(HstComparison comparison, int period) {
        return comparison.reporting().periods().get(period).gst34();
    }

    // Each reporting period's return, by the request's months

    /**
     * A quarter's regular return: 13% of $30,000 collected, $3,900, less $390 of credits on $3,000 of costs. Its quick
     * return: line 101 $33,900, at 8.8% $2,983.20, with no 1% credit for an election not in effect on the year's first
     * day (s. 17(1) D(a)(ii)).
     */
    @Test
    void anElectionTakingEffectInTheYearCoversItsPeriodsFromThatDay() {
        var comparison =
                compare(yearByMonths().fiscalYearStart(YEAR_START).quickElectionDay(LocalDate.parse("2026-04-01")));

        assertThat(comparison.reporting().periods()).hasSize(4);
        var first = gst34(comparison, 0);
        assertThat(first.method()).isEqualTo(HstComparison.Method.REGULAR);
        assertThat(first.collected()).isEqualTo(Money.of(3_900));
        assertThat(first.inputTaxCredits()).isEqualTo(Money.of(390));
        assertThat(first.netTax()).isEqualTo(Money.of(3_510));
        for (int period = 1; period < 4; period++) {
            var quick = gst34(comparison, period);
            assertThat(quick.method()).isEqualTo(HstComparison.Method.QUICK);
            assertThat(quick.salesAndOtherRevenue()).isEqualTo(Money.of(33_900));
            assertThat(quick.remittedOnRevenue()).isEqualTo(Money.of("2983.20"));
            assertThat(quick.adjustmentsDeducted()).isEqualTo(Money.ZERO);
            assertThat(quick.netTax()).isEqualTo(Money.of("2983.20"));
        }
        assertThat(comparison.quick().regularPeriodsNetTax()).isEqualTo(Money.of(3_510));
        assertThat(comparison.quick().netTax()).isEqualTo(Money.of("12459.60"));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of("12459.60"));
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(135_600))
                        .inEffectFrom(LocalDate.parse("2026-04-01"))
                        .build());
        assertThat(comparison.fiscalYear())
                .isEqualTo(HstComparison.FiscalYear.builder()
                        .start(YEAR_START)
                        .end(LocalDate.parse("2026-12-31"))
                        .build());
    }

    /**
     * In effect at the year's start and revoked from July 1 (ETA s. 227(3)(b)): the first two quarters by the quick
     * method, the 1% credit on the first $30,000 of the year's net specified supplies all in the first ($300), the last
     * two by the regular. It keeps the $7,800 the regular method collects in the two quarters less the $5,966.40 it
     * remits, with the credit, $2,133.60, and forgoes their $780 of credits.
     */
    @Test
    void aRevocationInTheYearLeavesTheLaterPeriodsToTheRegularMethod() {
        var comparison = compare(yearByMonths()
                .fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-07-01")));

        assertThat(gst34(comparison, 0).method()).isEqualTo(HstComparison.Method.QUICK);
        assertThat(gst34(comparison, 0).adjustmentsDeducted()).isEqualTo(Money.of(300));
        assertThat(gst34(comparison, 0).netTax()).isEqualTo(Money.of("2683.20"));
        assertThat(gst34(comparison, 1).method()).isEqualTo(HstComparison.Method.QUICK);
        assertThat(gst34(comparison, 1).adjustmentsDeducted()).isEqualTo(Money.ZERO);
        assertThat(gst34(comparison, 1).netTax()).isEqualTo(Money.of("2983.20"));
        assertThat(gst34(comparison, 2).method()).isEqualTo(HstComparison.Method.REGULAR);
        assertThat(gst34(comparison, 2).netTax()).isEqualTo(Money.of(3_510));
        assertThat(gst34(comparison, 3).method()).isEqualTo(HstComparison.Method.REGULAR);
        var quick = comparison.quick();
        assertThat(quick.eligible()).isTrue();
        assertThat(quick.adjustmentsDeducted()).isEqualTo(Money.of(300));
        assertThat(quick.regularPeriodsNetTax()).isEqualTo(Money.of(7_020));
        assertThat(quick.kept()).isEqualTo(Money.of("2133.60"));
        assertThat(quick.keptAfterForgoneCredits()).isEqualTo(Money.of("1353.60"));
        assertThat(quick.inEffectNextYear()).isFalse();
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(135_600))
                        .inEffectFrom(YEAR_START)
                        .lastDay(LocalDate.parse("2026-06-30"))
                        .build());
    }

    /** $1,200 of meals: $156 of credits, half added back, $78 (ETA s. 236(1)); by the regular method. */
    private static HstRequest.HstRequestBuilder mealsByMonths() {
        return year().mealsAndEntertainment(Money.of(1_200))
                .months(months(m -> m.mealsAndEntertainment(Money.of(100))))
                .quickMethodElected(false);
    }

    @Test
    void anAnnualFilersOneReturnAddsThisYearsMeals() {
        var comparison = compare(mealsByMonths().priorPeriod(HstComparison.Period.ANNUAL));

        assertThat(comparison.reporting().periods()).hasSize(1);
        var only = gst34(comparison, 0);
        assertThat(only.adjustmentsAdded()).isEqualTo(Money.of(78));
        assertThat(only.inputTaxCredits()).isEqualTo(Money.of(1_716));
        assertThat(only.netTax()).isEqualTo(Money.of(13_962));
    }

    /** ETA s. 236(1.1)(c): the period that begins immediately after the year takes the year's addition. */
    @Test
    void aQuarterlyFilersFirstReturnAddsLastYearsMeals() {
        var thisYears = compare(mealsByMonths());
        assertThat(gst34(thisYears, 0).adjustmentsAdded()).isEqualTo(Money.of(78));
        assertThat(gst34(thisYears, 1).adjustmentsAdded()).isEqualTo(Money.ZERO);
        assertThat(thisYears.regular().adjustmentsAdded()).isEqualTo(Money.of(78));

        var lastYears = compare(mealsByMonths().priorMealsAddition(Money.of(40)));
        assertThat(gst34(lastYears, 0).adjustmentsAdded()).isEqualTo(Money.of(40));
        assertThat(gst34(lastYears, 1).adjustmentsAdded()).isEqualTo(Money.ZERO);

        var monthly = compare(mealsByMonths().priorPeriod(HstComparison.Period.MONTHLY));
        assertThat(monthly.reporting().periods()).hasSize(12);
        assertThat(gst34(monthly, 0).adjustmentsAdded()).isEqualTo(Money.of(78));
        assertThat(gst34(monthly, 1).adjustmentsAdded()).isEqualTo(Money.ZERO);
    }

    /** ETA s. 236(1.1)(b): last year's one return, an annual filer's, added last year's. */
    @Test
    void theFirstReturnAfterAnAnnualYearAddsNoMeals() {
        var comparison = compare(
                mealsByMonths().priorPeriod(HstComparison.Period.ANNUAL).electedPeriod(HstComparison.Period.QUARTERLY));

        assertThat(comparison.reporting().period()).isEqualTo(HstComparison.Period.QUARTERLY);
        assertThat(gst34(comparison, 0).adjustmentsAdded()).isEqualTo(Money.ZERO);
        assertThat(comparison.regular().adjustmentsAdded()).isEqualTo(Money.ZERO);
    }

    /**
     * Each vehicle's credit in the return of its fiscal month, on its capital cost limit (ETA s. 201): a $50,000
     * vehicle of 2025 on $38,000, $4,940, in the third month, the first quarter's last; a $20,000 one, $2,600, in the
     * fourth, the second quarter's first; a $70,000 zero-emission one on $61,000, $7,930, in the seventh. Each quarter's
     * $3,000 of costs gives $390.
     */
    @Test
    void aPassengerVehiclesCreditIsItsFiscalMonthsReturns() {
        var comparison = compare(yearByMonths()
                .quickMethodElected(false)
                .passengerVehicles(List.of(vehicle(50_000, 3), vehicle(20_000, 4)))
                .zeroEmissionPassengerVehicles(List.of(vehicle(70_000, 7))));

        assertThat(gst34(comparison, 0).inputTaxCredits()).isEqualTo(Money.of(5_330));
        assertThat(gst34(comparison, 1).inputTaxCredits()).isEqualTo(Money.of(2_990));
        assertThat(gst34(comparison, 2).inputTaxCredits()).isEqualTo(Money.of(8_320));
        assertThat(gst34(comparison, 3).inputTaxCredits()).isEqualTo(Money.of(390));
        assertThat(comparison.regular().inputTaxCredits()).isEqualTo(Money.of(17_030));
    }

    private static HstRequest.PassengerVehicle vehicle(int cost, int fiscalMonth) {
        return HstRequest.PassengerVehicle.builder()
                .cost(Money.of(cost))
                .year(Year.of(2025))
                .fiscalMonth(fiscalMonth)
                .build();
    }

    // A dated year without its months

    /**
     * An annual filer's year, dated: one period, the fiscal year, its return the year's lines, due three months after
     * it (ETA s. 238(1)(a)(iii)); an instalment a quarter of the $14,040 net tax, each due a month after its fiscal
     * quarter (s. 237(1)), payable the next business day when that is a Saturday or Sunday.
     */
    @Test
    void anAnnualFilersDatedYearIsOneReturnAndFourInstalments() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.ANNUAL)
                .quickMethodElected(false));

        assertThat(comparison.reporting().periods())
                .containsExactly(HstComparison.ReportingPeriod.builder()
                        .period(HstComparison.Period.ANNUAL)
                        .fromMonth(1)
                        .toMonth(12)
                        .start(YEAR_START)
                        .end(LocalDate.parse("2026-12-31"))
                        .returnDue(due("2027-03-31", "2027-03-31"))
                        .gst34(HstComparison.Gst34.builder()
                                .method(HstComparison.Method.REGULAR)
                                .salesAndOtherRevenue(Money.of(120_000))
                                .collected(Money.of(15_600))
                                .adjustmentsAdded(Money.ZERO)
                                .inputTaxCredits(Money.of(1_560))
                                .adjustmentsDeducted(Money.ZERO)
                                .build())
                        .build());
        var annual = comparison.reporting().annual();
        assertThat(annual.lastQuarter()).isNull();
        assertThat(annual.netTax()).isEqualTo(Money.of(14_040));
        assertThat(annual.instalmentsRequired()).isTrue();
        assertThat(annual.instalment()).isEqualTo(Money.of(3_510));
        assertThat(annual.instalments())
                .containsExactly(
                        instalment("2026-04-30", "2026-04-30", 3_510),
                        instalment("2026-07-30", "2026-07-30", 3_510),
                        instalment("2026-10-30", "2026-10-30", 3_510),
                        instalment("2027-01-31", "2027-02-01", 3_510));
        assertThat(annual.instalmentsPaid()).isEqualTo(Money.of(14_040));
        assertThat(annual.balance()).isEqualTo(Money.ZERO);
        assertThat(annual.end()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(annual.returnDue()).isEqualTo(due("2027-03-31", "2027-03-31"));
        assertThat(annual.shortPeriodReturnDueMonthsAfterPeriod()).isNull();
    }

    /**
     * The same year on the quick method: line 101 $135,600, at 8.8% $11,932.80, less the 1% credit on its first
     * $30,000, $300: $11,632.80, a quarter of it each instalment.
     */
    @Test
    void anAnnualFilersDatedYearOnTheQuickMethodIsItsOneQuickReturn() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.ANNUAL)
                .quickMethodElected(true));

        assertThat(gst34(comparison, 0))
                .isEqualTo(HstComparison.Gst34.builder()
                        .method(HstComparison.Method.QUICK)
                        .salesAndOtherRevenue(Money.of(135_600))
                        .remittedOnRevenue(Money.of("11932.80"))
                        .ineligibleSuppliesTax(Money.ZERO)
                        .collected(Money.of("11932.80"))
                        .adjustmentsAdded(Money.ZERO)
                        .inputTaxCredits(Money.ZERO)
                        .adjustmentsDeducted(Money.of(300))
                        .build());
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of("11632.80"));
        assertThat(comparison.reporting().annual().instalment()).isEqualTo(Money.of("2908.20"));
        assertThat(comparison.elections()).isEmpty();
    }

    /** Each quarter's return is due a month after it (ETA s. 238(1)(b)); the year's lines aren't any one period's. */
    @Test
    void aQuarterlyFilersDatedYearWithoutItsMonthsDatesItsPeriodsWithoutTheirReturns() {
        var periods = compare(year().fiscalYearStart(YEAR_START)).reporting().periods();

        assertThat(periods).hasSize(4);
        assertThat(periods.getFirst())
                .isEqualTo(HstComparison.ReportingPeriod.builder()
                        .period(HstComparison.Period.QUARTERLY)
                        .fromMonth(1)
                        .toMonth(3)
                        .start(YEAR_START)
                        .end(LocalDate.parse("2026-03-31"))
                        .returnDue(due("2026-04-30", "2026-04-30"))
                        .build());
        assertThat(periods.getLast().start()).isEqualTo(LocalDate.parse("2026-10-01"));
        assertThat(periods.getLast().returnDue()).isEqualTo(due("2027-01-31", "2027-02-01"));
        assertThat(periods).allSatisfy(period -> assertThat(period.gst34()).isNull());
    }

    /** An undated year without months lists no periods. */
    @Test
    void anUndatedYearWithoutItsMonthsListsNoPeriods() {
        assertThat(compare(year()).reporting().periods()).isEmpty();
        assertThat(compare(year()).fiscalYear()).isNull();
        assertThat(compare(year()).quickMethodElection()).isNull();
    }

    @Test
    void aYearsLinesAreItsOneReturnOnlyForAQuickMethodCoveringAllOfIt() {
        var span = List.of(ReportingPeriods.Span.of(HstComparison.Period.ANNUAL, 0, 12, true));
        var comparison = compare(year().quickMethodElected(true));
        var partYear = comparison.quick().withRegularPeriodsNetTax(Money.of(1));

        assertThat(Gst34Returns.ofYear(span, comparison.regular(), comparison.quick()))
                .hasSize(1);
        assertThat(Gst34Returns.ofYear(span, comparison.regular(), partYear)).isNull();
    }

    private static HstComparison.Instalment instalment(String dueDate, String paymentDate, int amount) {
        return HstComparison.Instalment.builder()
                .dueDate(LocalDate.parse(dueDate))
                .paymentDate(LocalDate.parse(paymentDate))
                .amount(Money.of(amount))
                .build();
    }

    // An annual period cut short (ETA s. 248(2)(b), (3))

    /**
     * $8,000,000 of sales spread through the year: the second quarter's threshold amount, the first quarter's
     * $2,000,000, is over $1,500,000, so the annual period ends with the first quarter. Its net tax by the regular
     * method is 13% of $2,000,000, $260,000.
     */
    private static HstRequest.HstRequestBuilder annualEndingWithTheFirstQuarter() {
        return HstRequest.builder().sales(Money.of(8_000_000)).priorSupplies(Money.of(90_000));
    }

    /**
     * The short period's instalment base is its net tax annualized by its days (s. 237(2)(a)(i)): $260,000 × 365 / 90,
     * $1,054,444.44, less than last year's $2,000,000; a quarter of it, $263,611.11, due a month after the quarter, as
     * its return is (s. 238(1)(b)).
     */
    @Test
    void anAnnualPeriodCutShortAnnualizesItsInstalmentBaseByItsDays() {
        var comparison = compare(annualEndingWithTheFirstQuarter()
                .fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.ANNUAL)
                .priorNetTax(Money.of(2_000_000))
                .quickMethodElected(false));

        var annual = comparison.reporting().annual();
        assertThat(annual.lastQuarter()).isEqualTo(1);
        assertThat(annual.netTax()).isEqualTo(Money.of(260_000));
        assertThat(annual.instalment()).isEqualTo(Money.of("263611.11"));
        assertThat(annual.instalments())
                .containsExactly(HstComparison.Instalment.builder()
                        .dueDate(LocalDate.parse("2026-04-30"))
                        .paymentDate(LocalDate.parse("2026-04-30"))
                        .amount(Money.of("263611.11"))
                        .build());
        assertThat(annual.end()).isEqualTo(LocalDate.parse("2026-03-31"));
        assertThat(annual.returnDue()).isEqualTo(due("2026-04-30", "2026-04-30"));
        assertThat(annual.shortPeriodReturnDueMonthsAfterPeriod()).isEqualTo(1);
        assertThat(comparison.reporting().periods())
                .extracting(HstComparison.ReportingPeriod::period, HstComparison.ReportingPeriod::toMonth)
                .containsExactly(
                        tuple(HstComparison.Period.ANNUAL, 3),
                        tuple(HstComparison.Period.QUARTERLY, 6),
                        tuple(HstComparison.Period.QUARTERLY, 9),
                        tuple(HstComparison.Period.QUARTERLY, 12));
    }

    /**
     * The short period lies wholly under the method in effect on its first day. By the quick method: line 101
     * $2,260,000 at 8.8%, $198,880, less the $300 credit, $198,580.
     */
    @Test
    void theShortAnnualPeriodIsByTheQuickMethodTheBusinessChose() {
        var chosen = compare(annualEndingWithTheFirstQuarter()
                .priorRevenue(Money.of(500_000))
                .quickElectionDay(LocalDate.parse("2020-01-01"))
                .quickMethodElected(true));

        assertThat(chosen.reporting().period()).isEqualTo(HstComparison.Period.QUARTERLY);
        assertThat(chosen.quick().eligible()).isTrue();
        assertThat(chosen.quick().lastQuarter()).isEqualTo(1);
        assertThat(chosen.reporting().annual().lastQuarter()).isEqualTo(1);
        assertThat(chosen.reporting().annual().netTax()).isEqualTo(Money.of(198_580));
    }

    /**
     * A dated election in effect at the year's start and over the limit ends with the first fiscal quarter that
     * includes a reporting period (s. 16(2)(c)): an annual filer's short period, the first quarter, is still under it;
     * a quarterly filer's election ends the same day, but were it filing annually the period would be the regular
     * method's, as s. 16(2)(c) had ended it.
     */
    @Test
    void theShortAnnualPeriodOfADatedElectionOverTheLimitIsTheQuickMethodsOnlyForAnAnnualFiler() {
        var dated = annualEndingWithTheFirstQuarter()
                .fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .priorRevenue(Money.of(500_000));

        var annual = compare(dated.priorPeriod(HstComparison.Period.ANNUAL));
        assertThat(annual.reporting().annual().netTax()).isEqualTo(Money.of(198_580));
        assertThat(annual.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(500_000))
                        .inEffectFrom(YEAR_START)
                        .lastDay(LocalDate.parse("2026-03-31"))
                        .build());

        var quarterly = compare(dated.priorPeriod(null));
        assertThat(quarterly.reporting().annual().netTax()).isEqualTo(Money.of(260_000));

        var withinTheLimit = compare(dated.priorRevenue(Money.of(100_000)));
        assertThat(withinTheLimit.reporting().annual().netTax()).isEqualTo(Money.of(198_580));
    }

    // The quick method's election (Streamlined Accounting (GST/HST) Regulations s. 15, 16)

    /**
     * Over the limit on last fiscal year and filing annually all year, the election ended with last year (s.
     * 16(2)(b)).
     */
    @Test
    void anAnnualFilersElectionOverTheLimitEndedWithLastYear() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.ANNUAL)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .priorQuarterRevenue(List.of(Money.of(10)))
                .priorRevenue(Money.of("400000.01")));

        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().reasons())
                .containsExactly(OVER_LIMIT.formatted("in the last four fiscal quarters"));
        assertThat(comparison.quick().lastQuarter()).isNull();
        assertThat(comparison.quick().inEffectNextYear()).isFalse();
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of("400000.01"))
                        .lastDay(LocalDate.parse("2025-12-31"))
                        .build());
    }

    /**
     * Within the limit on last year, an annual filer's election ends with this year when this year's revenue with
     * HST, $452,000, next year's threshold amount, is over it (s. 16(2)(b)).
     */
    @Test
    void anAnnualFilersElectionEndsWithAYearOverTheLimit() {
        var annual = HstRequest.builder()
                .sales(Money.of(400_000))
                .fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.ANNUAL)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .priorRevenue(Money.of(100_000));

        var comparison = compare(annual);
        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(comparison.quick().fiscalYearRevenue()).isEqualTo(Money.of(452_000));
        assertThat(comparison.quick().inEffectNextYear()).isFalse();
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(100_000))
                        .inEffectFrom(YEAR_START)
                        .lastDay(LocalDate.parse("2026-12-31"))
                        .build());

        var atTheLimit = compare(annual.sales(Money.of("353982.30")));
        assertThat(atTheLimit.quick().fiscalYearRevenue()).isEqualTo(Money.of(400_000));
        assertThat(atTheLimit.quick().inEffectNextYear()).isTrue();
        assertThat(atTheLimit.quickMethodElection().lastDay()).isNull();
    }

    /** A revocation from the year's first day (ETA s. 227(3)(b)) leaves no period of the year under the election. */
    @Test
    void anElectionRevokedFromTheYearsFirstDayCoversNoneOfIt() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.of(400_000))
                .fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.ANNUAL)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(YEAR_START)
                .priorRevenue(Money.of(100_000)));

        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().reasons())
                .containsExactly("The election is revoked from the fiscal year's first day.");
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(100_000))
                        .lastDay(LocalDate.parse("2025-12-31"))
                        .build());
        assertThat(comparison.reporting().netTax())
                .isEqualTo(comparison.regular().netTax())
                .isEqualTo(Money.of(52_000));
    }

    /**
     * Over the limit, a quarterly filer's election ends with the first fiscal quarter (s. 16(2)(c)), remitting in it at
     * the rate of the period just before the year (s. 15(6)); a revocation taking effect later ends nothing more.
     */
    @Test
    void aQuarterlyFilersElectionOverTheLimitEndsWithTheFirstQuarterAtLastPeriodsRate() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-07-01"))
                .priorRevenue(Money.of(500_000))
                .priorQuickMethodRate(Rate.of("0.044")));

        var quick = comparison.quick();
        assertThat(quick.eligible()).isTrue();
        assertThat(quick.lastQuarter()).isEqualTo(1);
        assertThat(quick.remittanceRate()).isEqualTo(Rate.of("0.044"));
        // The quarter's line 101, $33,900, at 4.4%.
        assertThat(quick.remittedOnRevenue()).isEqualTo(Money.of("1491.60"));
        assertThat(comparison.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-03-31"));
    }

    /** A revocation from the third quarter remits its two quarters at this year's rate, whatever last period's. */
    @Test
    void anElectionCoveringMoreThanTheFirstQuarterRemitsAtThisYearsRate() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-07-01"))
                .priorRevenue(Money.of(100_000))
                .priorQuickMethodRate(Rate.of("0.044")));

        assertThat(comparison.quick().remittanceRate()).isEqualTo(Rate.of("0.088"));
        assertThat(comparison.quick().lastQuarter()).isNull();
        assertThat(comparison.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-06-30"));
    }

    /**
     * s. 15(6) uses last period's rate only when a revocation becomes effective in the first fiscal quarter: one
     * effective April 1 (the second quarter's first day) remits Q1 at this year's rate, while a monthly filer's
     * revocation effective March 1 (in Q1) remits at last period's rate.
     */
    @Test
    void aRevocationEffectiveOnTheSecondQuartersFirstDayRemitsAtThisYearsRate() {
        var q2Day1 = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-04-01"))
                .priorRevenue(Money.of(100_000))
                .priorQuickMethodRate(Rate.of("0.044")));

        assertThat(q2Day1.quick().remittanceRate()).isEqualTo(Rate.of("0.088"));
        assertThat(q2Day1.quick().lastQuarter()).isNull();
        assertThat(q2Day1.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-03-31"));

        var inQ1 = compare(year().fiscalYearStart(YEAR_START)
                .priorPeriod(HstComparison.Period.MONTHLY)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-03-01"))
                .priorRevenue(Money.of(100_000))
                .priorQuickMethodRate(Rate.of("0.044")));

        assertThat(inQ1.quick().remittanceRate()).isEqualTo(Rate.of("0.044"));
        assertThat(inQ1.quick().lastQuarter()).isNull();
        assertThat(inQ1.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-02-28"));
    }

    /**
     * An election not yet in effect may rely on either four quarters (s. 15(3)(a)): the lesser; one in effect tests
     * last fiscal year alone (s. 15(3)(b)).
     */
    @Test
    void anElectionBeingMadeTestsTheLesserOfItsTwoThresholdPeriods() {
        var either = year().fiscalYearStart(YEAR_START)
                .priorRevenue(Money.of(450_000))
                .priorRevenueEarlier(Money.of(300_000));

        var made = compare(either.quickElectionDay(YEAR_START));
        assertThat(made.quick().eligible()).isTrue();
        assertThat(made.quickMethodElection().totalThresholdAmount()).isEqualTo(Money.of(300_000));
        assertThat(made.quickMethodElection().inEffectFrom()).isEqualTo(YEAR_START);

        var inEffect = compare(either.quickElectionDay(LocalDate.parse("2025-06-01")));
        assertThat(inEffect.quickMethodElection().totalThresholdAmount()).isEqualTo(Money.of(450_000));
        assertThat(inEffect.quick().lastQuarter()).isEqualTo(1);
    }

    @Test
    void anElectionOverTheLimitSaysWhichPeriodItWasTestedOn() {
        var overOnBoth = compare(
                year().quickMethodElected(true).priorRevenue(Money.of(450_000)).priorRevenueEarlier(Money.of(500_000)));
        assertThat(overOnBoth.quick().eligible()).isFalse();
        assertThat(overOnBoth.quick().reasons())
                .containsExactly(OVER_LIMIT.formatted("in each four-quarter period it may test"));

        var overLastYear = compare(year().quickMethodElected(true).priorRevenue(Money.of(450_000)));
        assertThat(overLastYear.quick().reasons())
                .containsExactly(OVER_LIMIT.formatted("in the last four fiscal quarters"));

        var overThisYear = compare(HstRequest.builder().sales(Money.of(400_000)).quickMethodElected(true));
        assertThat(overThisYear.quick().reasons()).containsExactly(OVER_LIMIT.formatted("this year"));
        assertThat(overThisYear.reporting().netTax()).isEqualTo(Money.of(52_000));
        assertThat(overThisYear.quickMethodSaving()).isNull();
    }

    /**
     * An election taking effect July 1, 2028 tests the four fiscal quarters ending in either of the two before its own
     * (s. 15(3)(a)), each annualized by its days (s. 2(3)), 366 with February 29, 2028. This year's quarters are $60,000
     * of sales with their tax, $67,800 each. Ending June 30: $150,000 + $160,000 + $67,800 + $67,800 = $445,600, ×
     * 365/366 = $444,382.51; ending March 31: $70,000 + $150,000 + $160,000 + $67,800 = $447,800, more. Over the
     * limit, it doesn't take effect.
     */
    @Test
    void anElectionInTheYearTestsTheFourQuartersBeforeItsOwnAnnualizedByTheirDays() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.of(240_000))
                .fiscalYearStart(LocalDate.parse("2028-01-01"))
                .quickElectionDay(LocalDate.parse("2028-07-01"))
                .priorQuarterRevenue(List.of(
                        Money.of(50_000), Money.of(60_000), Money.of(70_000), Money.of(150_000), Money.of(160_000))));

        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of("444382.51"))
                        .build());
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().reasons())
                .containsExactly(OVER_LIMIT.formatted("in each four-quarter period it may test"));
    }

    /**
     * An election taking effect on the year's first day tests the four quarters ending with last year, $610,000, or
     * those a quarter earlier, the oldest of the five given among them: $50,000 + $60,000 + $70,000 + $80,000, $260,000,
     * the lesser.
     */
    @Test
    void anElectionOnTheYearsFirstDayMayRelyOnTheFourQuartersAQuarterEarlier() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(YEAR_START)
                .priorQuarterRevenue(List.of(
                        Money.of(50_000), Money.of(60_000), Money.of(70_000), Money.of(80_000), Money.of(400_000))));

        assertThat(comparison.quickMethodElection().totalThresholdAmount()).isEqualTo(Money.of(260_000));
        assertThat(comparison.quick().eligible()).isTrue();
    }

    /** An excluded business's election is no election, whatever its threshold amount (s. 16(1)(a)). */
    @Test
    void anExcludedBusinessCannotUseTheQuickMethod() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .priorRevenue(Money.of(500_000))
                .excludedBusiness(true));

        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().reasons())
                .containsExactly(
                        "This kind of business (legal, accounting, bookkeeping, financial or tax consulting...) can't"
                                + " use it.",
                        OVER_LIMIT.formatted("in the last four fiscal quarters"));
        assertThat(comparison.quick().lastQuarter()).isNull();
        assertThat(comparison.quick().inEffectNextYear()).isFalse();
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(500_000))
                        .build());
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(14_040));
    }

    /** In effect before the year, it tests last fiscal year's revenue, not the quarters an election being made reads. */
    @Test
    void anElectionInEffectTestsLastFiscalYearWhateverTheQuartersGiven() {
        var comparison = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-06-01"))
                .priorRevenue(Money.of(100_000))
                .priorQuarterRevenue(List.of(Money.of(200_000), Money.of(200_000), Money.of(200_000))));

        assertThat(comparison.quickMethodElection().totalThresholdAmount()).isEqualTo(Money.of(100_000));
        assertThat(comparison.quick().eligible()).isTrue();
    }

    /** The goods rate needs the cost of property for sale to be 40% at least of the basic threshold amount. */
    @Test
    void theGoodsRateNeedsFortyPerCentOfTheBasicThresholdAmountInGoodsForSale() {
        var goods = year().businessType(HstRequest.BusinessType.GOODS_FOR_RESALE)
                .quickMethodElected(true)
                .basicThresholdSupplies(Money.of(100_000));

        assertThat(compare(goods.costOfPropertyForSale(Money.of(40_000)))
                        .quick()
                        .remittanceRate())
                .isEqualTo(Rate.of("0.044"));
        assertThat(compare(goods.costOfPropertyForSale(Money.of("39999.99")))
                        .quick()
                        .remittanceRate())
                .isEqualTo(Rate.of("0.088"));
        assertThat(compare(goods.costOfPropertyForSale(null).basicThresholdSupplies(null))
                        .quick()
                        .remittanceRate())
                .isEqualTo(Rate.of("0.044"));
    }

    /** s. 17(1): D is capped at $30,000, so the quick method's net tax has no step there. */
    @Test
    void theQuickMethodsNetTaxHasNoStepAtTheCreditsLimit() {
        // $26,548.67 of sales is $30,000.00 of revenue with 13%.
        var at = compare(HstRequest.builder().sales(Money.of("26548.67"))).quick();
        assertThat(at.adjustmentsDeducted()).isEqualTo(Money.of(300));
        for (String beside : List.of("26548.66", "26548.68")) {
            var next = compare(HstRequest.builder().sales(Money.of(beside))).quick();
            assertThat(next.netTax().minus(at.netTax()).abs()).isLessThanOrEqualTo(Money.of("0.03"));
        }
    }

    /**
     * ETA s. 236(1): half the credits on $1,000 of meals and entertainment, $65 of $130, and a fifth of those on $1,000
     * of long-haul truck drivers' meals, $26, are added back.
     */
    @Test
    void theMealsAdditionIsHalfTheirCreditAndAFifthOfTheTruckDrivers() {
        var regular = compare(HstRequest.builder()
                        .sales(Money.of(120_000))
                        .mealsAndEntertainment(Money.of(1_000))
                        .longHaulTruckDriverMeals(Money.of(1_000)))
                .regular();

        assertThat(regular.inputTaxCredits()).isEqualTo(Money.of(260));
        assertThat(regular.adjustmentsAdded()).isEqualTo(Money.of(91));
        assertThat(regular.netTax()).isEqualTo(Money.of(15_431));
    }

    // The reporting period (ETA s. 245 to 249)

    @Test
    void anElectedPeriodIsTheYearsWhileItsThresholdAmountAllowsIt() {
        var monthly =
                compare(year().electedPeriod(HstComparison.Period.MONTHLY)).reporting();
        assertThat(monthly.period()).isEqualTo(HstComparison.Period.MONTHLY);
        assertThat(monthly.electablePeriods())
                .containsExactly(HstComparison.Period.QUARTERLY, HstComparison.Period.ANNUAL);
        assertThat(monthly.monthlyFromQuarter()).isNull();

        // Over $1,500,000 an annual period can't be elected (s. 248(1)).
        var notAnnual = compare(year().priorSupplies(Money.of("1500000.01")).electedPeriod(HstComparison.Period.ANNUAL))
                .reporting();
        assertThat(notAnnual.period()).isEqualTo(HstComparison.Period.QUARTERLY);
        assertThat(notAnnual.electablePeriods()).containsExactly(HstComparison.Period.MONTHLY);
        assertThat(notAnnual.annual()).isNull();

        var annual = compare(year().priorSupplies(Money.of(1_500_000)).electedPeriod(HstComparison.Period.ANNUAL))
                .reporting();
        assertThat(annual.period()).isEqualTo(HstComparison.Period.ANNUAL);
        assertThat(annual.returnDueMonthsAfterPeriod()).isEqualTo(3);

        // An election outranks the period carried from last year.
        var elected = compare(
                        year().priorPeriod(HstComparison.Period.MONTHLY).electedPeriod(HstComparison.Period.QUARTERLY))
                .reporting();
        assertThat(elected.period()).isEqualTo(HstComparison.Period.QUARTERLY);
    }

    /**
     * Without the associates' supplies by month, last year's are spread evenly through the year's quarters (ETA s.
     * 249(2)(b)): $1,350,000 of supplies in the first month, with a quarter of the associates' $400,000, is $1,450,000
     * before the second quarter, within $1,500,000; with half, $1,550,000 before the third, over it: the annual period
     * ends with the second quarter.
     */
    @Test
    void theAssociatesSuppliesNotGivenByMonthAreSpreadThroughTheQuarters() {
        var comparison = compare(frontLoaded(1_350_000, m -> m)
                .priorSupplies(Money.of(100_000))
                .associatedSupplies(Money.of(400_000))
                .priorPeriod(HstComparison.Period.ANNUAL));

        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(Money.of(500_000));
        assertThat(comparison.reporting().annual().lastQuarter()).isEqualTo(2);
    }

    /**
     * By month, the reporting period's quarters count the associates' supplies made in Canada (ETA s. 249(2)(b)):
     * $10,000 a month of their $100,000. $1,450,000 with the first quarter's $30,000 is within $1,500,000; with two
     * quarters' $60,000, $1,510,000, over it.
     */
    @Test
    void theAssociatesSuppliesByMonthCountThoseMadeInCanada() {
        var comparison = compare(frontLoaded(
                        1_450_000,
                        m -> m.associatedSupplies(Money.of(100_000)).associatedSuppliesInCanada(Money.of(10_000)))
                .priorSupplies(Money.of(100_000))
                .associatedSupplies(Money.of(400_000))
                .associatedSuppliesInCanada(Money.of(40_000))
                .priorPeriod(HstComparison.Period.ANNUAL));

        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(Money.of(140_000));
        assertThat(comparison.reporting().annual().lastQuarter()).isEqualTo(2);
    }

    /** A year whose sales are all its first month's. */
    private static HstRequest.HstRequestBuilder frontLoaded(
            int sales, UnaryOperator<HstRequest.Month.MonthBuilder> each) {
        return HstRequest.builder()
                .sales(Money.of(sales))
                .months(IntStream.range(0, 12)
                        .mapToObj(
                                k -> each.apply(HstRequest.Month.builder().sales(k == 0 ? Money.of(sales) : Money.ZERO))
                                        .build())
                        .toList());
    }

    // The simplified method (Streamlined Accounting (GST/HST) Regulations Part V.1)

    /**
     * A quarter's threshold amount leaves out the sales of real property that is capital property made before it (s.
     * 21.1(2)(a)): $4,400,000 of sales, $1,200,000 of them such, spread through the year. Before the second quarter
     * $1,100,000 less $300,000, within $1,000,000; before the third $2,200,000 less $600,000, over it: the method ends
     * at the end of that quarter, the third (s. 21.2(2)(a)).
     */
    @Test
    void theSimplifiedMethodsQuartersLeaveOutCapitalRealPropertySoldBeforeThem() {
        var simplified = compare(HstRequest.builder()
                        .sales(Money.of(4_400_000))
                        .realPropertySales(Money.of(1_200_000))
                        .capitalRealPropertySales(Money.of(1_200_000))
                        .priorSupplies(Money.of(900_000)))
                .simplified();

        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(
                        HstComparison.QuarterThreshold.builder().lastQuarter(3).build());
    }

    /**
     * An election in effect whose year's threshold amount is over the limit ends with the first quarter (s.
     * 21.2(2)(b)): the purchases under it are the first quarter's, $12,000 of the year's $24,000 by its months, $13,560
     * with their tax; without months, a quarter of the year's, $6,780.
     */
    @Test
    void theSimplifiedMethodEndingWithTheFirstQuarterCoversItsPurchases() {
        var elected = HstRequest.builder()
                .sales(Money.of(120_000))
                .taxableExpenses(Money.of(24_000))
                .priorSupplies(Money.of("1000000.01"))
                .simplifiedMethodElected(true);

        var spread = compare(elected).simplified();
        assertThat(spread.eligible()).isTrue();
        assertThat(spread.ending())
                .isEqualTo(HstComparison.YearThreshold.builder().build());
        assertThat(spread.purchasesIncludingTax()).isEqualTo(Money.of(6_780));
        assertThat(spread.inputTaxCredits()).isEqualTo(Money.of(3_120));

        var byMonths = compare(elected.months(IntStream.range(0, 12)
                        .mapToObj(k -> HstRequest.Month.builder()
                                .sales(Money.of(10_000))
                                .taxableExpenses(k == 0 || k == 3 ? Money.of(12_000) : Money.ZERO)
                                .build())
                        .toList()))
                .simplified();
        assertThat(byMonths.ending())
                .isEqualTo(HstComparison.YearThreshold.builder().build());
        assertThat(byMonths.purchasesIncludingTax()).isEqualTo(Money.of(13_560));
    }

    // The election left to the calculator (ETA s. 227, Form GST74)

    /** Counts the pure calculator's filings. */
    private static final class Counted extends DefaultHstCalculator {

        private final DefaultHstCalculator pure;
        private int filings;

        Counted(DefaultHstCalculator pure) {
            super(null, null, null, null, null, null, null, "counted");
            this.pure = pure;
        }

        @Override
        HstComparison compare(Elected<HstRequest> elected) {
            filings++;
            return pure.compare(elected);
        }
    }

    private static Counted counted() {
        return new Counted(HstBeanConfig.defaultHstCalculator(
                ReferenceDataTestUtils.of(), List.of(HstTestUtils.ONTARIO), TimeLimitsTestUtils.of(), "test"));
    }

    /** The quick method's $11,632.80 is less than the regular's $15,600 on no costs: elected. */
    @Test
    void theElectionLeftOutIsMadeWhereTheQuickMethodLeavesLess() {
        var pure = counted();
        var comparison = new ElectingHstCalculator(pure)
                .compare(HstRequest.builder().sales(Money.of(120_000)).build());

        assertThat(comparison.elections())
                .containsExactly(ElectionMade.builder()
                        .election("GST74")
                        .option("ELECTED")
                        .policy("LEAST_TAX")
                        .build());
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of("11632.80"));
        assertThat(comparison.quickMethodSaving())
                .isEqualTo(HstComparison.QuickMethodSaving.builder()
                        .saves(true)
                        .amount(Money.of("3967.20"))
                        .build());
        assertThat(pure.filings).isEqualTo(2);
    }

    /**
     * The regular method's $15,600 less $13,000 of credits is less than the quick method's: not elected, and the filing
     * the policy read is the answer, not filed again.
     */
    @Test
    void theElectionLeftOutIsNotMadeWhereTheRegularMethodLeavesLess() {
        var pure = counted();
        var comparison = new ElectingHstCalculator(pure)
                .compare(HstRequest.builder()
                        .sales(Money.of(120_000))
                        .taxableExpenses(Money.of(100_000))
                        .build());

        assertThat(comparison.elections())
                .containsExactly(ElectionMade.builder()
                        .election("GST74")
                        .option("NOT_ELECTED")
                        .policy("LEAST_TAX")
                        .build());
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(2_600));
        assertThat(comparison.quickMethodSaving())
                .isEqualTo(HstComparison.QuickMethodSaving.builder()
                        .saves(false)
                        .amount(Money.of("9032.80"))
                        .build());
        assertThat(pure.filings).isEqualTo(1);
    }

    @Test
    void anElectionGivenIsOnePureFiling() {
        var pure = counted();
        var comparison = new ElectingHstCalculator(pure)
                .compare(HstRequest.builder()
                        .sales(Money.of(120_000))
                        .quickMethodElected(false)
                        .build());

        assertThat(comparison.elections()).isEmpty();
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(15_600));
        assertThat(pure.filings).isEqualTo(1);
    }

    // The response

    @Test
    void theAmountsTakenAreAddedToTheResponsesWarnings() {
        var warning = Warning.builder()
                .code("TAKEN")
                .message("An amount taken")
                .about(List.of())
                .build();
        var comparison = compare(year());

        assertThat(comparison.warnings()).isEmpty();
        assertThat(comparison.withAmountsTaken(List.of(warning)).warnings()).containsExactly(warning);
        assertThat(comparison.province()).isEqualTo(Province.ON);
        assertThat(comparison.rate()).isEqualTo(Rate.of("0.13"));
    }

    /**
     * Part-year quick-method equivalence (ETA ss. 236(1.1)(c), 227(6)): with even monthly figures and meals expenses,
     * the no-months path matches the 12-months GST34 path both when period 0 is regular-method (adding
     * {@code priorMealsAddition}) and when period 0 is quick-method (adding nil).
     */
    @Test
    void partYearQuickMethodMatchesTwelveMonthsWithMealsRecapture() {
        // Period 0 regular (Q1), Q2-Q4 quick: priorMealsAddition ($120) applies in Q1.
        var q2StartNoMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .mealsAndEntertainment(Money.of(12_000))
                .priorMealsAddition(Money.of(120)));
        var q2StartByMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .mealsAndEntertainment(Money.of(12_000))
                .priorMealsAddition(Money.of(120))
                .months(months(m -> m.mealsAndEntertainment(Money.of(1_000)))));
        assertThat(q2StartNoMonths.quick().regularPeriodsNetTax()).isEqualTo(Money.of("3240.00"));
        assertThat(q2StartNoMonths.quick().netTax()).isEqualTo(Money.of("12189.60"));
        assertThat(q2StartNoMonths.quick().regularPeriodsNetTax())
                .isEqualTo(q2StartByMonths.quick().regularPeriodsNetTax());
        assertThat(q2StartNoMonths.quick().netTax())
                .isEqualTo(q2StartByMonths.quick().netTax());

        // Period 0 quick (Q1-Q2), revoked July 1 (Q3-Q4 regular): period 0 is quick-method -> nil meals addition.
        var q3RevokeNoMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-07-01"))
                .mealsAndEntertainment(Money.of(12_000))
                .priorMealsAddition(Money.of(120)));
        var q3RevokeByMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(LocalDate.parse("2026-07-01"))
                .mealsAndEntertainment(Money.of(12_000))
                .priorMealsAddition(Money.of(120))
                .months(months(m -> m.mealsAndEntertainment(Money.of(1_000)))));
        assertThat(q3RevokeNoMonths.quick().regularPeriodsNetTax()).isEqualTo(Money.of("6240.00"));
        assertThat(q3RevokeNoMonths.quick().netTax()).isEqualTo(Money.of("11906.40"));
        assertThat(q3RevokeNoMonths.quick().regularPeriodsNetTax())
                .isEqualTo(q3RevokeByMonths.quick().regularPeriodsNetTax());
        assertThat(q3RevokeNoMonths.quick().netTax())
                .isEqualTo(q3RevokeByMonths.quick().netTax());

        // Omitted priorMealsAddition with priorPeriod = ANNUAL (ETA s. 236(1.1)(b) -> nil) vs QUARTERLY (falls back
        // to this year's addition = $780.00).
        var annualPriorNoMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .priorPeriod(HstComparison.Period.ANNUAL)
                .electedPeriod(HstComparison.Period.QUARTERLY)
                .mealsAndEntertainment(Money.of(12_000)));
        var annualPriorByMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .priorPeriod(HstComparison.Period.ANNUAL)
                .electedPeriod(HstComparison.Period.QUARTERLY)
                .mealsAndEntertainment(Money.of(12_000))
                .months(months(m -> m.mealsAndEntertainment(Money.of(1_000)))));
        assertThat(annualPriorNoMonths.quick().regularPeriodsNetTax()).isEqualTo(Money.of("3120.00"));
        assertThat(annualPriorNoMonths.quick().netTax())
                .isEqualTo(annualPriorByMonths.quick().netTax());

        var quarterlyPriorNoMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .priorPeriod(HstComparison.Period.QUARTERLY)
                .mealsAndEntertainment(Money.of(12_000)));
        var quarterlyPriorByMonths = compare(year().fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .priorPeriod(HstComparison.Period.QUARTERLY)
                .mealsAndEntertainment(Money.of(12_000))
                .months(months(m -> m.mealsAndEntertainment(Money.of(1_000)))));
        assertThat(quarterlyPriorNoMonths.quick().regularPeriodsNetTax()).isEqualTo(Money.of("3900.00"));
        assertThat(quarterlyPriorNoMonths.quick().netTax())
                .isEqualTo(quarterlyPriorByMonths.quick().netTax());
    }
}
