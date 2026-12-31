package com.jagsits.financial.hst;

import static com.jagsits.financial.hst.HstTestUtils.compare;
import static com.jagsits.financial.hst.HstTestUtils.due;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The HST calculator's due days, instalments, quick method election and goods rate at cases worked by hand from the law
 * (ETA ss. 227, 237, 238, 245 to 248; Interpretation Act ss. 26, 28, 35(1); Streamlined Accounting (GST/HST)
 * Regulations ss. 2(2), 2(3), 15, 16, 17(1)).
 */
class HstWorkedExamplesTest implements WithAssertions {

    // Due days and instalments

    /**
     * A quarterly filer whose fiscal year starts April 1, 2026. Each return one month after its quarter (s. 238(1)(b)):
     * June 30 to July 30 (s. 28(c), the same number), September 30 to October 30, December 31 to January 31, 2027, a
     * Sunday, so Monday February 1 (s. 26), March 31 to April 30. Filing annually instead, three months after March 31,
     * 2027: June 30, a Wednesday.
     */
    @Test
    void aQuarterlyFiler() {
        var comparison =
                compare(HstRequest.builder().sales(Money.of(400_000)).fiscalYearStart(LocalDate.parse("2026-04-01")));

        assertThat(comparison.fiscalYear().end()).isEqualTo(LocalDate.parse("2027-03-31"));
        var periods = comparison.reporting().periods();
        assertThat(periods)
                .hasSize(4)
                .allSatisfy(period -> assertThat(period.period()).isEqualTo(HstComparison.Period.QUARTERLY));
        assertThat(periods.get(0).end()).isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(periods.get(0).returnDue()).isEqualTo(due("2026-07-30", "2026-07-30"));
        assertThat(periods.get(1).returnDue()).isEqualTo(due("2026-10-30", "2026-10-30"));
        assertThat(periods.get(2).returnDue()).isEqualTo(due("2027-01-31", "2027-02-01"));
        assertThat(periods.get(3).start()).isEqualTo(LocalDate.parse("2027-01-01"));
        assertThat(periods.get(3).returnDue()).isEqualTo(due("2027-04-30", "2027-04-30"));
        assertThat(comparison.reporting().annual().returnDue()).isEqualTo(due("2027-06-30", "2027-06-30"));
    }

    /**
     * An annual filer from July 1, 2026 to June 30, 2027 on the regular method: $13,000 collected on $100,000 of sales,
     * $2,600 of credits on $20,000, net tax $10,400; last year's $8,000, so the instalment base is $8,000 (s. 237(2)),
     * $2,000 a quarter, each due a month after its quarter: October 30, 2026; February 1, 2027 (January 31 a Sunday);
     * April 30 and July 30, 2027. The return is due three months after June 30, 2027 (s. 238(1)(a)(iii)): September 30,
     * the National Day for Truth and Reconciliation (s. 35(1) "holiday"), so October 1. Left to pay with it: $10,400 less
     * $8,000.
     */
    @Test
    void anAnnualFilerWithInstalmentsAndAHolidayDueDay() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.of(100_000))
                .taxableExpenses(Money.of(20_000))
                .excludedBusiness(true)
                .priorNetTax(Money.of(8_000))
                .priorPeriod(HstComparison.Period.ANNUAL)
                .priorSuppliesInCanada(Money.of(100_000))
                .fiscalYearStart(LocalDate.parse("2026-07-01")));

        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(10_400));
        var periods = comparison.reporting().periods();
        assertThat(periods).hasSize(1);
        assertThat(periods.getFirst().period()).isEqualTo(HstComparison.Period.ANNUAL);
        assertThat(periods.getFirst().end()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(periods.getFirst().returnDue()).isEqualTo(due("2027-09-30", "2027-10-01"));
        var annual = comparison.reporting().annual();
        assertThat(annual.instalments())
                .extracting(
                        HstComparison.Instalment::dueDate,
                        HstComparison.Instalment::paymentDate,
                        HstComparison.Instalment::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2026-10-30"), LocalDate.parse("2026-10-30"), Money.of(2_000)),
                        tuple(LocalDate.parse("2027-01-31"), LocalDate.parse("2027-02-01"), Money.of(2_000)),
                        tuple(LocalDate.parse("2027-04-30"), LocalDate.parse("2027-04-30"), Money.of(2_000)),
                        tuple(LocalDate.parse("2027-07-30"), LocalDate.parse("2027-07-30"), Money.of(2_000)));
        assertThat(annual.balance()).isEqualTo(Money.of(2_400));
        assertThat(annual.amountOwing()).isEqualTo(Money.of(2_400));
        assertThat(annual.refundClaimed()).isEqualTo(Money.ZERO);
    }

    // The quick method's election

    /**
     * Elected before 2026, last year's total threshold amount $400,000.01. Filing quarterly, the first quarter includes a
     * reporting period over $400,000 (s. 16(2)(c)), so the election ends with March 31, 2026. Filing annually all year,
     * 2026 is the first fiscal year that is a reporting period over it, so (b) ended it with 2025.
     */
    @Test
    void anElectionCeasesWhenTheThresholdIsCrossed() {
        var quarterly = HstRequest.builder()
                .sales(Money.of(800_000))
                .priorSuppliesInCanada(Money.of(2_000_000))
                .priorRevenue(Money.of("400000.01"))
                .quickMethodElected(true)
                .quickElectionDay(LocalDate.parse("2024-01-01"))
                .fiscalYearStart(LocalDate.parse("2026-01-01"));

        assertThat(compare(quarterly).quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of("400000.01"))
                        .inEffectFrom(LocalDate.parse("2026-01-01"))
                        .lastDay(LocalDate.parse("2026-03-31"))
                        .build());

        var annual =
                compare(quarterly.priorSuppliesInCanada(Money.of(1_000_000)).priorPeriod(HstComparison.Period.ANNUAL));
        assertThat(annual.reporting().periods()).hasSize(1);
        assertThat(annual.reporting().periods().getFirst().period()).isEqualTo(HstComparison.Period.ANNUAL);
        assertThat(annual.quickMethodElection().inEffectFrom()).isNull();
        assertThat(annual.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2025-12-31"));
    }

    /**
     * Elected April 1, 2025, under the threshold: a revocation may take effect on April 1, 2026, the first day of a
     * quarter a year on (ETA s. 227(4.1)(a)), ending it with March 31; on January 1 it can't.
     */
    @Test
    void aRevocationTakesEffectAYearOn() {
        var elected = HstRequest.builder()
                .sales(Money.of(300_000))
                .priorRevenue(Money.of(300_000))
                .quickMethodElected(true)
                .quickElectionDay(LocalDate.parse("2025-04-01"))
                .quickRevocationDay(LocalDate.parse("2026-04-01"))
                .fiscalYearStart(LocalDate.parse("2026-01-01"));

        var election = compare(elected).quickMethodElection();
        assertThat(election.inEffectFrom()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(election.lastDay()).isEqualTo(LocalDate.parse("2026-03-31"));

        assertThatThrownBy(() -> compare(elected.quickRevocationDay(LocalDate.parse("2026-01-01"))))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        refused -> assertThat(refused.getErrors())
                                .containsExactly(ValidationError.of(
                                        "quickRevocationDay",
                                        "must be at least a year after the election took effect")));
    }

    /**
     * An election taking effect July 1, 2028, the third quarter: its threshold period is the four quarters ending June
     * 30, 2028 or March 31, 2028 (s. 15(3)(a)), each of 366 days (February 29, 2028). Ending in June, $87,500 twice in
     * 2027 and $113,000 twice in 2028 ($100,000 of sales with 13%), $401,000 × 365 / 366 = $399,904.37; ending in March,
     * $200,000 + $87,500 × 2 + $113,000 = $488,000, so $486,666.67. The lesser is at most $400,000 (s. 16(1)(b)).
     */
    @Test
    void anElectionInALeapYear() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.of(400_000))
                .months(IntStream.range(0, 12)
                        .mapToObj(m -> HstRequest.Month.builder()
                                .sales(m % 3 == 0 ? Money.of(100_000) : Money.ZERO)
                                .build())
                        .toList())
                .priorQuarterRevenue(
                        Stream.of(0, 0, 200_000, 87_500, 87_500).map(Money::of).toList())
                .quickElectionDay(LocalDate.parse("2028-07-01"))
                .fiscalYearStart(LocalDate.parse("2028-01-01")));

        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of("399904.37"))
                        .inEffectFrom(LocalDate.parse("2028-07-01"))
                        .build());
    }

    /**
     * A quarterly filer for 2026 electing from April 1, the five quarters before given as having no supplies, so either
     * threshold period (s. 15(3)(a)) is within $400,000. $400,000 of sales and $40,000 of taxable expenses, a quarter in
     * each. The first quarter is the regular method's: $13,000 collected less $1,300 of credits, $11,700. The rest the
     * quick method's (s. 17(1)): $300,000 with 13%, $339,000, at 8.8% is $29,832; no 1% credit, the election not in
     * effect on the year's first day (D(a)(ii)). The year's net tax is $41,532.
     */
    @Test
    void anElectionFromTheSecondQuarter() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.of(400_000))
                .taxableExpenses(Money.of(40_000))
                .priorSuppliesInCanada(Money.of(400_000))
                .priorQuarterRevenue(List.of(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO))
                .quickElectionDay(LocalDate.parse("2026-04-01"))
                .fiscalYearStart(LocalDate.parse("2026-01-01")));

        assertThat(comparison.reporting().periods().get(1).start()).isEqualTo(LocalDate.parse("2026-04-01"));
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.ZERO)
                        .inEffectFrom(LocalDate.parse("2026-04-01"))
                        .build());
        assertThat(comparison.quick().regularPeriodsNetTax()).isEqualTo(Money.of(11_700));
        assertThat(comparison.quick().remittedOnRevenue()).isEqualTo(Money.of(29_832));
        assertThat(comparison.quick().adjustmentsDeducted()).isEqualTo(Money.ZERO);
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(41_532));
    }

    /**
     * A monthly filer for 2026 (s. 246), elected January 1, 2025 within the limit, revoking from August 1 (a year on,
     * ETA s. 227(4.1)(a)): the quick method January to July, the regular after. $240,000 of sales and $24,000 of taxable
     * expenses spread evenly. Seven months: $140,000 with 13%, $158,200, at 8.8% $13,921.60, less the 1% credit on
     * $30,000, $300 (in effect on the year's first day, D(c)(i)): $13,621.60. Five months: $13,000 collected less
     * $1,300 of credits, $11,700. The year's net tax is $25,321.60.
     */
    @Test
    void aRevocationInTheThirdQuarter() {
        var comparison = compare(monthlyRevoking(LocalDate.parse("2026-08-01"), null));

        assertThat(comparison.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-07-31"));
        assertThat(comparison.quick().remittedOnRevenue()).isEqualTo(Money.of("13921.60"));
        assertThat(comparison.quick().adjustmentsDeducted()).isEqualTo(Money.of(300));
        assertThat(comparison.quick().regularPeriodsNetTax()).isEqualTo(Money.of(11_700));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of("25321.60"));
    }

    /**
     * The same, revoking from March 1, in the first fiscal quarter, last year's last period at the goods rate, 4.4%:
     * January and February end in that quarter, so they remit at it (s. 15(6)), not this year's 8.8%. Two months:
     * $45,200 at 4.4%, $1,988.80, less $300: $1,688.80. Ten months regular: $26,000 less $2,600, $23,400. The year's net
     * tax is $25,088.80.
     */
    @Test
    void aFirstQuarterRevocationRemitsAtLastPeriodsRate() {
        var comparison = compare(monthlyRevoking(LocalDate.parse("2026-03-01"), Rate.of("0.044")));

        assertThat(comparison.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-02-28"));
        assertThat(comparison.quick().remittanceRate()).isEqualTo(Rate.of("0.044"));
        assertThat(comparison.quick().remittedOnRevenue()).isEqualTo(Money.of("1988.80"));
        assertThat(comparison.quick().regularPeriodsNetTax()).isEqualTo(Money.of(23_400));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of("25088.80"));
    }

    /**
     * A monthly filer, services, elected June 1, 2024, revoking from March 1, 2026 (a period's first day more than a
     * year on, ETA s. 227(4.1)(a)), in the first fiscal quarter; last period's rate the goods rate, 4.4%. $120,000 of
     * sales and $6,000 of taxable expenses spread evenly. January and February remit at 4.4% (s. 15(6)): line 101
     * $22,600, × 4.4% = $994.40, the 1% credit on all of it, under $30,000, $226: $768.40. March to December by the
     * regular method: $13,000 less ten twelfths of $780, $650: $12,350. Net tax $13,118.40; the regular method's $15,600
     * less $780, $14,820; kept $2,600 − $994.40 + $226 = $1,831.60. Its last day February 28; not in effect next year.
     */
    @Test
    void aFirstQuarterRevocationsCreditIsOnTheRevenueBelowItsLimit() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.of(120_000))
                .taxableExpenses(Money.of(6_000))
                .priorPeriod(HstComparison.Period.MONTHLY)
                .priorRevenue(Money.of(113_000))
                .fiscalYearStart(LocalDate.parse("2026-01-01"))
                .quickElectionDay(LocalDate.parse("2024-06-01"))
                .quickRevocationDay(LocalDate.parse("2026-03-01"))
                .priorQuickMethodRate(Rate.of("0.044")));

        var quick = comparison.quick();
        assertThat(quick.remittanceRate()).isEqualTo(Rate.of("0.044"));
        assertThat(quick.salesAndOtherRevenue()).isEqualTo(Money.of(22_600));
        assertThat(quick.remittedOnRevenue()).isEqualTo(Money.of("994.40"));
        assertThat(quick.adjustmentsDeducted()).isEqualTo(Money.of(226));
        assertThat(quick.regularPeriodsNetTax()).isEqualTo(Money.of(12_350));
        assertThat(quick.netTax()).isEqualTo(Money.of("13118.40"));
        assertThat(quick.kept()).isEqualTo(Money.of("1831.60"));
        assertThat(quick.inEffectNextYear()).isFalse();
        assertThat(comparison.regular().netTax()).isEqualTo(Money.of(14_820));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of("13118.40"));
        assertThat(comparison.quickMethodElection().lastDay()).isEqualTo(LocalDate.parse("2026-02-28"));
    }

    /**
     * A quarterly filer for 2026, elected from January 1, 2024: filed on 2023's four quarters, $350,000 over 365 days,
     * within $400,000 (s. 16(1)(b)). 2024, of 366 days, its revenue with HST $452,000, is the threshold period of 2025's
     * periods (s. 15(3)(b)): $452,000 × 365 / 366 = $450,765.03 (s. 2(3)), over, so s. 16(2)(c) ended the election with
     * 2025's first quarter; none is in effect this year, though last year's $339,000 alone would let it carry on. Its
     * total threshold amount here is last year's $339,000, no day in effect; not in effect next year. $300,000 of
     * sales, no purchases: the regular method's $39,000, the year's net tax.
     */
    @Test
    void anElectionEndedByAnEarlierYearIsNotInEffect() {
        var comparison = compare(testedOn("452000"));

        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().reasons()).hasSize(1);
        assertThat(comparison.quick().reasons().getFirst()).startsWith("The election ended before the fiscal year");
        assertThat(comparison.quick().inEffectNextYear()).isFalse();
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(339_000))
                        .build());
        assertThat(comparison.regular().collected()).isEqualTo(Money.of(39_000));
        assertThat(comparison.regular().netTax()).isEqualTo(Money.of(39_000));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(39_000));
    }

    /**
     * The same, 2024's revenue with HST $401,000: × 365 / 366 = $399,904.37, within $400,000, so s. 16(2) didn't end it
     * though the revenue is over. In effect at this year's start, tested on last year's $339,000, it applies all year
     * and carries on: $339,000 × 8.8% = $29,832, less the 1% credit on $30,000, $300: $29,532, the year's net tax
     * against the regular method's $39,000.
     */
    @Test
    void anEarlierYearIsTestedAnnualizedByItsDays() {
        var comparison = compare(testedOn("401000"));

        var quick = comparison.quick();
        assertThat(quick.eligible()).isTrue();
        assertThat(quick.inEffectNextYear()).isTrue();
        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(339_000))
                        .inEffectFrom(LocalDate.parse("2026-01-01"))
                        .build());
        assertThat(quick.salesAndOtherRevenue()).isEqualTo(Money.of(339_000));
        assertThat(quick.remittedOnRevenue()).isEqualTo(Money.of(29_832));
        assertThat(quick.adjustmentsDeducted()).isEqualTo(Money.of(300));
        assertThat(quick.netTax()).isEqualTo(Money.of(29_532));
        assertThat(comparison.regular().netTax()).isEqualTo(Money.of(39_000));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.of(29_532));
    }

    /** Elected from 2024 on 2023's $350,000; 2024's revenue as given over its 366 days; last year's $339,000. */
    private static HstRequest.HstRequestBuilder testedOn(String revenue2024) {
        return HstRequest.builder()
                .sales(Money.of(300_000))
                .priorRevenue(Money.of(339_000))
                .priorPeriod(HstComparison.Period.QUARTERLY)
                .fiscalYearStart(LocalDate.parse("2026-01-01"))
                .quickElectionDay(LocalDate.parse("2024-01-01"))
                .electionThresholdPeriods(List.of(
                        HstRequest.ThresholdPeriod.builder()
                                .revenue(Money.of(350_000))
                                .build(),
                        HstRequest.ThresholdPeriod.builder()
                                .revenue(Money.of(revenue2024))
                                .days(366)
                                .build()));
    }

    private static HstRequest.HstRequestBuilder monthlyRevoking(LocalDate revocation, @Nullable Rate priorQuickRate) {
        return HstRequest.builder()
                .sales(Money.of(240_000))
                .taxableExpenses(Money.of(24_000))
                .priorRevenue(Money.of(300_000))
                .electedPeriod(HstComparison.Period.MONTHLY)
                .quickMethodElected(true)
                .quickElectionDay(LocalDate.parse("2025-01-01"))
                .quickRevocationDay(revocation)
                .priorQuickMethodRate(priorQuickRate)
                .fiscalYearStart(LocalDate.parse("2026-01-01"));
    }

    // The quick method's goods rate (s. 15(5)(a): the cost "at least 40%" of the basic threshold amount)

    /**
     * A corporation selling goods changed its year end: its last fiscal year ran January 1 to May 26, 2026, 146 days,
     * this one starts May 27. On the quick method since January 1, 2024, in effect at the year's start, so the threshold
     * period is that short year (s. 15(3)(b)): its revenue with tax $100,000, all taxable supplies made in Canada, the
     * basic threshold supplies too; the goods bought to sell cost $45,000 with their tax. The total threshold amount,
     * $100,000 × 365 / 146 = $250,000 (s. 2(3)(a)), within $400,000. The goods rate: the cost (s. 15(1)) and the basic
     * threshold amount (s. 2(2)) are each × 365 / 146, so it is $45,000 against 40% of $100,000, $40,000: at least, 4.4%
     * (annualizing the basic amount alone would give 8.8%). This year's $200,000 of sales: line 101 $226,000, line 103
     * Step 1 $9,944.00; the 1% credit on the first $30,000, the election in effect on the year's first day (s. 17(1)
     * D), $300: line 109 $9,644.00. Kept: $26,000 less $9,944 plus $300, $16,356.
     */
    @Test
    void aShortThresholdPeriodTakesItsOwnFigures() {
        var comparison = compare(goods("100000", "45000", 146)
                .quickMethodElected(null)
                .fiscalYearStart(LocalDate.parse("2026-05-27"))
                .quickElectionDay(LocalDate.parse("2024-01-01")));

        assertThat(comparison.quickMethodElection())
                .isEqualTo(HstComparison.QuickMethodElection.builder()
                        .totalThresholdAmount(Money.of(250_000))
                        .inEffectFrom(LocalDate.parse("2026-05-27"))
                        .build());
        var quick = comparison.quick();
        assertThat(quick.remittanceRate()).isEqualTo(Rate.of("0.044"));
        assertThat(quick.salesAndOtherRevenue()).isEqualTo(Money.of(226_000));
        assertThat(quick.remittedOnRevenue()).isEqualTo(Money.of(9_944));
        assertThat(quick.ineligibleSuppliesTax()).isEqualTo(Money.ZERO);
        assertThat(quick.adjustmentsDeducted()).isEqualTo(Money.of(300));
        assertThat(quick.netTax()).isEqualTo(Money.of(9_644));
        assertThat(quick.kept()).isEqualTo(Money.of(16_356));
    }

    /** 40% of $100,000 is $40,000: at it, the goods rate ("at least"); a cent under, the services rate. */
    @Test
    void theTieTakesTheGoodsRate() {
        for (int days : new int[] {146, 365}) {
            assertThat(compare(goods("100000", "39999.99", days)).quick().remittanceRate())
                    .isEqualTo(Rate.of("0.088"));
            assertThat(compare(goods("100000", "40000", days)).quick().remittanceRate())
                    .isEqualTo(Rate.of("0.044"));
            assertThat(compare(goods("100000", "40000.01", days)).quick().remittanceRate())
                    .isEqualTo(Rate.of("0.044"));
        }
    }

    /**
     * A 366-day year: basic supplies $366,000, 40% is $146,400; a cost of $146,250 is under it: 8.8% (annualizing the
     * basic figure alone, 40% of $365,000 is $146,000, would give 4.4%). Line 103 before the credit: $226,000 × 8.8%,
     * $19,888.
     */
    @Test
    void aLeapYearUnderFortyPercent() {
        var quick = compare(goods("366000", "146250", 366)).quick();

        assertThat(quick.remittanceRate()).isEqualTo(Rate.of("0.088"));
        assertThat(quick.remittedOnRevenue()).isEqualTo(Money.of(19_888));
        assertThat(compare(goods("366000", "146400", 366)).quick().remittanceRate())
                .isEqualTo(Rate.of("0.044"));
    }

    private static HstRequest.HstRequestBuilder goods(String basic, String cost, int days) {
        return HstRequest.builder()
                .sales(Money.of(200_000))
                .businessType(HstRequest.BusinessType.GOODS_FOR_RESALE)
                .costOfPropertyForSale(Money.of(cost))
                .priorRevenue(Money.of(basic))
                .basicThresholdSupplies(Money.of(basic))
                .priorYearDays(days)
                .quickMethodElected(true);
    }
}
