package com.jagsits.financial.hst;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.hst.HstTestUtils.NO_SALES;
import static com.jagsits.financial.hst.HstTestUtils.amounts;
import static com.jagsits.financial.hst.HstTestUtils.compare;
import static com.jagsits.financial.hst.HstTestUtils.instalments;
import static com.jagsits.financial.hst.HstTestUtils.month;
import static com.jagsits.financial.hst.HstTestUtils.quarters;
import static com.jagsits.financial.hst.HstTestUtils.quickLines;
import static com.jagsits.financial.hst.HstTestUtils.regularLines;
import static com.jagsits.financial.hst.HstTestUtils.returned;
import static com.jagsits.financial.hst.HstTestUtils.returns;
import static com.jagsits.financial.hst.HstTestUtils.simplifiedLines;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.hst.HstComparison.Period;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The HST calculator's reporting periods, their returns and an annual filer's instalments at whole cases worked by hand
 * from the law before the engine ran (ETA ss. 236, 237, 238, 245, 248, 249), with each method's lines for the same year
 * (s. 165; Streamlined Accounting (GST/HST) Regulations ss. 2(3), 17(1), 21.1 to 21.4). Each asserts the figures its
 * working gives.
 */
class HstReportingWorkedExamplesTest implements WithAssertions {

    // An annual period cut short by a quarter's threshold amount (ETA s. 248(2)(b), (3))

    /**
     * A services business, $1,200,000 of taxable supplies last fiscal year, all in Canada; this year $4,000,000 of sales
     * spread evenly and $200,000 of taxable expenses. The threshold amount is last year's $1,200,000 (s. 249(1)):
     * quarterly (s. 245(2)(c)), annual or monthly by election. Filing annually, the third quarter's threshold amount, the
     * supplies of the two before it, $2,000,000, is over $1,500,000, so the annual period ends with the second quarter
     * (s. 248(2)(b)), the two a period of their own (s. 248(3)), its return a month after (s. 238(1)(b)). Regular: 13% ×
     * $4,000,000 = $520,000 less 13% × $200,000 = $26,000: $494,000, the short period's half $247,000. Its instalment
     * base the lesser of that annualized (s. 237(2)(a)(i)), $494,000, and last year's (not given: this year's): a
     * quarter, $123,500, for each of its two quarters. Simplified: last year's $1,200,000 is over $1,000,000, not
     * available (s. 21.2(1)(a)); as computed, 13/113 × $226,000 = $26,000, net $494,000. Quick: this year's revenue
     * $4,520,000 is over $400,000; as computed, 8.8% × $4,520,000 = $397,760 less the 1% credit on $30,000, $300:
     * $397,460; kept $520,000 − $397,760 + $300 = $122,540.
     */
    @Test
    void anAnnualPeriodEndsWithTheSecondQuarter() {
        var comparison = compare(HstRequest.builder()
                .sales(money("4000000"))
                .taxableExpenses(money("200000"))
                .priorSupplies(money("1200000")));

        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("1200000"));
        assertThat(reporting.period()).isEqualTo(Period.QUARTERLY);
        assertThat(reporting.electablePeriods()).containsExactlyInAnyOrder(Period.ANNUAL, Period.MONTHLY);
        assertThat(reporting.netTax()).isEqualTo(money("494000"));
        assertThat(reporting.annual().lastQuarter()).isEqualTo(2);
        assertThat(reporting.annual().shortPeriodReturnDueMonthsAfterPeriod()).isEqualTo(1);
        assertThat(reporting.annual().netTax()).isEqualTo(money("247000"));
        assertThat(reporting.annual().instalment()).isEqualTo(money("123500"));
        assertThat(instalments(comparison)).containsExactly(amounts("123500", "123500"));
        assertThat(regularLines(comparison)).containsExactly(amounts("520000", "26000", "494000"));
        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(comparison.simplified().purchasesIncludingTax()).isEqualTo(money("226000"));
        assertThat(comparison.simplified().inputTaxCredits()).isEqualTo(money("26000"));
        assertThat(comparison.simplified().netTax()).isEqualTo(money("494000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("4520000", "397760", "300", "397460", "122540"));
    }

    /**
     * The same year with $40,000 of food, beverages and entertainment. Regular: $520,000 collected; credits $26,000 and
     * $5,200 on the meals, $31,200; half the meals' credits added back (ETA s. 236(1)), $2,600 on line 104: net tax
     * $491,400. The short period of the first two quarters: $260,000 collected less half the year's credits, $15,600,
     * $244,400, without the meals' addition: the fiscal year isn't the reporting period, so it is made in the period
     * beginning immediately after it (s. 236(1.1)(c)). Its instalment base the lesser of $244,400 annualized, $488,800,
     * and this year's $491,400: a quarter, $122,200. Simplified (not available): purchases with tax $271,200 × 13/113 =
     * $31,200, the addition $2,600, net $491,400. Quick (not available): $397,460 as before, no meals credits to add
     * back; kept $122,540.
     */
    @Test
    void theShortPeriodLeavesTheMealsAdditionToTheNextYear() {
        var comparison = compare(HstRequest.builder()
                .sales(money("4000000"))
                .taxableExpenses(money("200000"))
                .mealsAndEntertainment(money("40000"))
                .priorSupplies(money("1200000")));

        assertThat(comparison.regular().adjustmentsAdded()).isEqualTo(money("2600"));
        assertThat(regularLines(comparison)).containsExactly(amounts("520000", "31200", "491400"));
        var annual = comparison.reporting().annual();
        assertThat(annual.lastQuarter()).isEqualTo(2);
        assertThat(annual.netTax()).isEqualTo(money("244400"));
        assertThat(annual.instalment()).isEqualTo(money("122200"));
        assertThat(instalments(comparison)).containsExactly(amounts("122200", "122200"));
        assertThat(comparison.simplified().purchasesIncludingTax()).isEqualTo(money("271200"));
        assertThat(comparison.simplified().inputTaxCredits()).isEqualTo(money("31200"));
        assertThat(comparison.simplified().adjustmentsAdded()).isEqualTo(money("2600"));
        assertThat(comparison.simplified().netTax()).isEqualTo(money("491400"));
        assertThat(quickLines(comparison)).containsExactly(amounts("4520000", "397760", "300", "397460", "122540"));
        assertThat(comparison.quick().adjustmentsAdded()).isEqualTo(Money.ZERO);
    }

    /**
     * $300,000 of supplies last fiscal year, $300,000 of revenue with HST in the four quarters before it, $4,000,000 of
     * sales this year spread evenly, no purchases. Regular: $520,000. Quick: the total threshold amount, $300,000, is
     * within $400,000 (s. 2(3), 16(1)): 8.8% × $4,520,000 = $397,760 less $300, $397,460, the net tax reporting takes;
     * kept $122,540. Simplified: eligible, it ends with the third quarter, whose threshold amount, $2,000,000, is over
     * $1,000,000 (s. 21.2(2)(a)); no purchases, net $520,000. Filing annually, the annual period ends with the second
     * quarter (s. 248(2)(b)); its net tax by the quick method: $2,260,000 × 8.8% = $198,880 less the 1% credit on its
     * first $30,000 (s. 17(1) D(c)(i)), $198,580. The instalment base the lesser of $198,580 × 365 / half a 365-day year,
     * $397,160 (the credit annualized with it), and this year's $397,460: a quarter, $99,290. Written for a defect: the
     * year's $397,460 stood in for (a), giving $99,365.
     */
    @Test
    void aShortPeriodByTheQuickMethodAnnualizesItsCredit() {
        var comparison = compare(HstRequest.builder()
                .sales(money("4000000"))
                .priorSupplies(money("300000"))
                .priorRevenue(money("300000")));

        assertThat(regularLines(comparison)).containsExactly(amounts("520000", "0", "520000"));
        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison)).containsExactly(amounts("4520000", "397760", "300", "397460", "122540"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("122540"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("397460"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending())
                .isEqualTo(
                        HstComparison.QuarterThreshold.builder().lastQuarter(3).build());
        assertThat(comparison.simplified().netTax()).isEqualTo(money("520000"));
        var annual = comparison.reporting().annual();
        assertThat(annual.lastQuarter()).isEqualTo(2);
        assertThat(annual.netTax()).isEqualTo(money("198580"));
        assertThat(annual.instalment()).isEqualTo(money("99290"));
        assertThat(instalments(comparison)).containsExactly(amounts("99290", "99290"));
    }

    /**
     * An annual filer last year, its threshold amount $1,000,000, carried (s. 245(2)(a)(ii)); this year's
     * $6,000,000.01 of sales all in the third quarter. The fourth quarter's threshold amount, $6,000,000.01, is over
     * $6,000,000, so it is monthly (s. 245(2)(b)(i), overriding (a)), and the annual period ends with the third quarter,
     * a period of its own (s. 248(3)), its return a month after. Its return: line 101 $6,000,000 (to the dollar,
     * RC4022), 13% of the sales $780,000.0013, $780,000.00; the three months none. Instalment base the lesser of
     * $780,000 × 365 / three quarters of 365 days, $1,040,000, and this year's $780,000: $195,000 for each of the three
     * quarters. Quick (not available): line 101 $6,780,000, × 8.8% $596,640, less $300: $596,340; kept $780,000 −
     * $596,640 + $300 = $183,660. Simplified (not available): line 101 $6,000,000, net $780,000.
     */
    @Test
    void theFourthQuarterTurnsMonthlyAtTheCent() {
        var comparison = compare(HstRequest.builder()
                .sales(money("6000000.01"))
                .priorSuppliesInCanada(money("1000000"))
                .priorPeriod(Period.ANNUAL)
                .months(quarters(
                        NO_SALES, NO_SALES, NO_SALES, month("6000000.01").build(), NO_SALES)));

        var reporting = comparison.reporting();
        assertThat(reporting.period()).isEqualTo(Period.ANNUAL);
        assertThat(reporting.electablePeriods()).containsExactlyInAnyOrder(Period.QUARTERLY, Period.MONTHLY);
        assertThat(reporting.monthlyFromQuarter()).isEqualTo(4);
        assertThat(reporting.annual().lastQuarter()).isEqualTo(3);
        assertThat(reporting.annual().shortPeriodReturnDueMonthsAfterPeriod()).isEqualTo(1);
        assertThat(reporting.annual().netTax()).isEqualTo(money("780000"));
        assertThat(reporting.annual().instalment()).isEqualTo(money("195000"));
        assertThat(instalments(comparison)).containsExactly(amounts("195000", "195000", "195000"));
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.ANNUAL, 9, "780000"),
                        returned(Period.MONTHLY, 10, "0"),
                        returned(Period.MONTHLY, 11, "0"),
                        returned(Period.MONTHLY, 12, "0"));
        var annualReturn = reporting.periods().getFirst().gst34();
        assertThat(annualReturn.salesAndOtherRevenue()).isEqualTo(money("6000000"));
        assertThat(annualReturn.collected()).isEqualTo(money("780000"));
        assertThat(comparison.regular().salesAndOtherRevenue()).isEqualTo(money("6000000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("780000", "0", "780000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("6780000", "596640", "300", "596340", "183660"));
        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(comparison.simplified().salesAndOtherRevenue()).isEqualTo(money("6000000"));
        assertThat(comparison.simplified().netTax()).isEqualTo(money("780000"));
    }

    // A quarter's threshold amount (ETA s. 249(2); Streamlined Accounting (GST/HST) Regulations s. 21.1(2))

    /**
     * $300,000 of supplies last year, the associate's $600,000; this year's sales $50,000, $50,000, $150,000 and
     * $150,000 by quarter with $10,000 of taxable expenses each. The associate's supplies in its quarters ending in each
     * of this year's: $900,000 ($850,000 in Canada), $600,000, none, none. Simplified: the year's $900,000 is within
     * $1,000,000; a quarter's takes the associate's in the quarters before it wherever made (s. 21.1(2)(b)): the
     * third's $100,000 + $1,500,000 is over, so it ends with the third (s. 21.2(2)(a)). Its credits: $33,900 of
     * purchases with tax × 13/113 = $3,900, and $1,300 at 13% after (s. 21.4(2)): $5,200, net $46,800. Regular: $52,000
     * less $5,200, $46,800; each quarter's return $5,200, $5,200, $18,200, $18,200. Quick: $452,000 with the associate's
     * $600,000 and its tax is over $400,000; as computed, $39,776 less $300, $39,476; kept $12,524. Reporting: the
     * year's $900,000, quarterly, annual or monthly by election; filing annually, a quarter's takes the associate's made
     * in Canada (s. 249(2)(b)): the third's $100,000 + $850,000 + $600,000 = $1,550,000 is over $1,500,000, so the annual
     * period ends with the second quarter. Its net tax $13,000 less $2,600, $10,400, annualized $20,800, less than this
     * year's: instalments of $5,200.
     */
    @Test
    void theAssociatesSuppliesByQuarterEndTheSimplifiedMethodAndTheAnnualPeriod() {
        var associates = month("0").associatedSupplies(Money.ZERO).build();
        var comparison = compare(HstRequest.builder()
                .sales(money("400000"))
                .taxableExpenses(money("40000"))
                .priorSupplies(money("300000"))
                .associatedSupplies(money("600000"))
                .months(quarters(
                        associates,
                        month("50000")
                                .taxableExpenses(money("10000"))
                                .associatedSupplies(money("900000"))
                                .associatedSuppliesInCanada(money("850000"))
                                .build(),
                        month("50000")
                                .taxableExpenses(money("10000"))
                                .associatedSupplies(money("600000"))
                                .build(),
                        month("150000")
                                .taxableExpenses(money("10000"))
                                .associatedSupplies(Money.ZERO)
                                .build(),
                        month("150000")
                                .taxableExpenses(money("10000"))
                                .associatedSupplies(Money.ZERO)
                                .build())));

        var simplified = comparison.simplified();
        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(
                        HstComparison.QuarterThreshold.builder().lastQuarter(3).build());
        assertThat(simplified.purchasesIncludingTax()).isEqualTo(money("33900"));
        assertThat(simplified.inputTaxCredits()).isEqualTo(money("5200"));
        assertThat(simplified.netTax()).isEqualTo(money("46800"));
        assertThat(regularLines(comparison)).containsExactly(amounts("52000", "5200", "46800"));
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.QUARTERLY, 3, "5200"),
                        returned(Period.QUARTERLY, 6, "5200"),
                        returned(Period.QUARTERLY, 9, "18200"),
                        returned(Period.QUARTERLY, 12, "18200"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("452000", "39776", "300", "39476", "12524"));
        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("900000"));
        assertThat(reporting.period()).isEqualTo(Period.QUARTERLY);
        assertThat(reporting.monthlyFromQuarter()).isNull();
        assertThat(reporting.annual().lastQuarter()).isEqualTo(2);
        assertThat(reporting.annual().netTax()).isEqualTo(money("10400"));
        assertThat(reporting.annual().instalment()).isEqualTo(money("5200"));
        assertThat(instalments(comparison)).containsExactly(amounts("5200", "5200"));
    }

    /**
     * $1,200,000 of sales this year, nothing of last year's given: $600,000 in the first quarter, $400,000 of it the
     * building the business ran from (capital property), $200,000 in each other; no purchases. Regular: $156,000; the
     * returns $78,000, $26,000, $26,000, $26,000. Quick: this year's revenue without the building, $904,000, is over
     * $400,000 (s. 2(3)(a)); as computed, line 101 $904,000 × 8.8% = $79,552, plus the building's tax in full, $52,000
     * (s. 17(1)'s B): $131,552, less $300: $131,252; kept $156,000 − $131,552 + $300 = $24,748. Simplified: the threshold
     * amount leaves the building out (s. 21.1(1)(a)): $800,000, eligible; the quarters' $200,000 and $400,000 (s.
     * 21.1(2)(a)): it lasts the year; net $156,000. Reporting: the threshold amount without the building, $800,000 (ETA
     * s. 249(1)(a)): quarterly; filing annually the quarters' $200,000 and $400,000 (s. 249(2)(a)) keep it annual all
     * year; instalments a quarter of $156,000, $39,000.
     */
    @Test
    void capitalRealPropertyIsLeftOutOfEveryThresholdAmount() {
        var comparison = compare(HstRequest.builder()
                .sales(money("1200000"))
                .realPropertySales(money("400000"))
                .capitalRealPropertySales(money("400000"))
                .months(quarters(
                        NO_SALES,
                        month("600000")
                                .realPropertySales(money("400000"))
                                .capitalRealPropertySales(money("400000"))
                                .build(),
                        month("200000").build(),
                        month("200000").build(),
                        month("200000").build())));

        assertThat(regularLines(comparison)).containsExactly(amounts("156000", "0", "156000"));
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.QUARTERLY, 3, "78000"),
                        returned(Period.QUARTERLY, 6, "26000"),
                        returned(Period.QUARTERLY, 9, "26000"),
                        returned(Period.QUARTERLY, 12, "26000"));
        var quick = comparison.quick();
        assertThat(quick.eligible()).isFalse();
        assertThat(quick.ineligibleSuppliesTax()).isEqualTo(money("52000"));
        assertThat(quick.collected()).isEqualTo(money("131552"));
        assertThat(quickLines(comparison)).containsExactly(amounts("904000", "79552", "300", "131252", "24748"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending()).isNull();
        assertThat(comparison.simplified().netTax()).isEqualTo(money("156000"));
        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("800000"));
        assertThat(reporting.period()).isEqualTo(Period.QUARTERLY);
        assertThat(reporting.monthlyFromQuarter()).isNull();
        assertThat(reporting.annual().lastQuarter()).isNull();
        assertThat(reporting.annual().instalment()).isEqualTo(money("39000"));
        assertThat(instalments(comparison)).containsExactly(amounts("39000", "39000", "39000", "39000"));
    }

    /**
     * $2,000,000 of sales this year, $1,600,000, $200,000, $100,000 and $100,000 by quarter; $100,000 of taxable
     * expenses, $10,000 in each of the first three quarters and $70,000 in the fourth; $800,000 of supplies last year.
     * Simplified: eligible, the second quarter's threshold amount, $1,600,000, is over $1,000,000: it ends with the
     * second (s. 21.2(2)(a); spread evenly it wouldn't). Credits: $22,600 of purchases with tax × 13/113 = $2,600, the
     * rest $80,000 at 13%, $10,400: $13,000, net $247,000. Regular: $260,000 less $13,000, $247,000; the returns
     * $206,700, $24,700, $11,700 and $3,900. Filing annually, the second quarter's threshold amount ends the annual
     * period with the first quarter (s. 248(2)(b)), its own net tax $208,000 less $1,300, $206,700; annualized $826,800,
     * more than this year's $247,000: one instalment of $61,750. Quick (not available): $198,880 less $300, $198,580;
     * kept $61,420.
     */
    @Test
    void aFrontLoadedYearEndsTheSimplifiedMethodAndTheAnnualPeriodEarly() {
        var comparison = compare(HstRequest.builder()
                .sales(money("2000000"))
                .taxableExpenses(money("100000"))
                .priorSupplies(money("800000"))
                .months(quarters(
                        NO_SALES,
                        month("1600000").taxableExpenses(money("10000")).build(),
                        month("200000").taxableExpenses(money("10000")).build(),
                        month("100000").taxableExpenses(money("10000")).build(),
                        month("100000").taxableExpenses(money("70000")).build())));

        var simplified = comparison.simplified();
        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(
                        HstComparison.QuarterThreshold.builder().lastQuarter(2).build());
        assertThat(simplified.purchasesIncludingTax()).isEqualTo(money("22600"));
        assertThat(simplified.inputTaxCredits()).isEqualTo(money("13000"));
        assertThat(simplified.netTax()).isEqualTo(money("247000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("260000", "13000", "247000"));
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.QUARTERLY, 3, "206700"),
                        returned(Period.QUARTERLY, 6, "24700"),
                        returned(Period.QUARTERLY, 9, "11700"),
                        returned(Period.QUARTERLY, 12, "3900"));
        var annual = comparison.reporting().annual();
        assertThat(annual.lastQuarter()).isEqualTo(1);
        assertThat(annual.netTax()).isEqualTo(money("206700"));
        assertThat(annual.instalment()).isEqualTo(money("61750"));
        assertThat(instalments(comparison)).containsExactly(amounts("61750"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("2260000", "198880", "300", "198580", "61420"));
    }

    // The reporting period by the year's threshold amount (ETA s. 245(2), 248(1), 249(1))

    /**
     * $300,000 of sales and $10,000 of taxable expenses; last year $280,000 of supplies, all in Canada, its net tax
     * $30,000 and its reporting period the fiscal year. The threshold amount, $280,000, would let an annual election
     * take effect (s. 248(1)), and none other is made: s. 245(2)(a)(ii) carries the annual period, its return three
     * months after (s. 238(1)(a)); quarterly or monthly by election. The quarters' $75,000 and $150,000 keep it annual
     * all year. Quick: $339,000, within $400,000: 8.8% = $29,832 less $300, $29,532; kept $9,468; it saves $8,168.
     * Regular: $37,700. Simplified: 13/113 × $11,300 = $1,300, $37,700. Instalments: the quick method's $29,532 and
     * last year's $30,000 both $3,000 or more; a quarter of the lesser, $7,383 (s. 237).
     */
    @Test
    void lastYearsAnnualPeriodCarriesOver() {
        var comparison = compare(HstRequest.builder()
                .sales(money("300000"))
                .taxableExpenses(money("10000"))
                .priorSupplies(money("280000"))
                .priorNetTax(money("30000"))
                .priorPeriod(Period.ANNUAL));

        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("280000"));
        assertThat(reporting.period()).isEqualTo(Period.ANNUAL);
        assertThat(reporting.returnDueMonthsAfterPeriod()).isEqualTo(3);
        assertThat(reporting.electablePeriods()).containsExactlyInAnyOrder(Period.QUARTERLY, Period.MONTHLY);
        assertThat(reporting.annual().lastQuarter()).isNull();
        assertThat(quickLines(comparison)).containsExactly(amounts("339000", "29832", "300", "29532", "9468"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("8168"));
        assertThat(regularLines(comparison)).containsExactly(amounts("39000", "1300", "37700"));
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "37700"));
        assertThat(reporting.netTax()).isEqualTo(money("29532"));
        assertThat(instalments(comparison)).containsExactly(amounts("7383", "7383", "7383", "7383"));
    }

    /**
     * $2,000,000 of sales and $100,000 of taxable expenses; last year $1,800,000 of supplies, all in Canada, its period
     * the fiscal month. Over $1,500,000 no annual election (s. 248(1)); without the carry-over quarterly (s. 245(2)(c)),
     * but the last period was a fiscal month and no election is made, so s. 245(2)(b)(ii) keeps it monthly, returns a
     * month after; quarterly the only election; no annual part. Regular: $260,000 less $13,000, $247,000. Quick:
     * $2,260,000, over $400,000; as computed, $198,880 less $300: $198,580; kept $61,420. Simplified: last year's
     * $1,800,000 over $1,000,000; as computed, 13/113 × $113,000 = $13,000, $247,000.
     */
    @Test
    void lastYearsMonthlyPeriodCarriesOver() {
        var comparison = compare(HstRequest.builder()
                .sales(money("2000000"))
                .taxableExpenses(money("100000"))
                .priorSupplies(money("1800000"))
                .priorPeriod(Period.MONTHLY));

        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("1800000"));
        assertThat(reporting.period()).isEqualTo(Period.MONTHLY);
        assertThat(reporting.returnDueMonthsAfterPeriod()).isEqualTo(1);
        assertThat(reporting.electablePeriods()).containsExactly(Period.QUARTERLY);
        assertThat(reporting.annual()).isNull();
        assertThat(regularLines(comparison)).containsExactly(amounts("260000", "13000", "247000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("2260000", "198880", "300", "198580", "61420"));
        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("113000", "13000", "247000"));
    }

    /**
     * $1,600,000 of sales and $100,000 of taxable expenses; last year $1,300,000 of supplies and an associate's
     * $200,000. The threshold amount is last year's with the associate's (s. 249(1)), $1,500,000: annual may be elected
     * up to it ("does not exceed", s. 248(1)). Written for a defect: this year's $1,800,000 made it quarterly. The
     * quarters' $400,000 and $800,000 keep an annual period all year. Regular: $208,000 less $13,000, $195,000:
     * instalments of $48,750. Simplified: the same $1,500,000 is over $1,000,000; as computed, $195,000. Quick: this
     * year's $1,808,000 with the associate's, over $400,000; as computed, $159,104 less $300: $158,804; kept $49,196.
     */
    @Test
    void anAnnualPeriodMayBeElectedAtTheThreshold() {
        var comparison = compare(HstRequest.builder()
                .sales(money("1600000"))
                .taxableExpenses(money("100000"))
                .priorSupplies(money("1300000"))
                .associatedSupplies(money("200000")));

        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("1500000"));
        assertThat(reporting.electablePeriods()).containsExactlyInAnyOrder(Period.ANNUAL, Period.MONTHLY);
        assertThat(reporting.annual().lastQuarter()).isNull();
        assertThat(regularLines(comparison)).containsExactly(amounts("208000", "13000", "195000"));
        assertThat(reporting.netTax()).isEqualTo(money("195000"));
        assertThat(instalments(comparison)).containsExactly(amounts("48750", "48750", "48750", "48750"));
        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(comparison.simplified().netTax()).isEqualTo(money("195000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("1808000", "159104", "300", "158804", "49196"));
    }

    /**
     * $1,200,000 of sales and $100,000 of taxable expenses; last year $1,700,000 of supplies, $300,000 of them exports,
     * so $1,400,000 made in Canada; an associate's $100,000, half exported. The simplified method's threshold takes
     * supplies wherever made (Streamlined Accounting (GST/HST) Regulations s. 21.1(1)): $1,800,000, over $1,000,000,
     * not available; as computed, $13,000 of credits, $143,000. The reporting period's takes those made in Canada
     * without exports (ETA s. 249(1)): $1,450,000, so annual may be elected; the regular method's $143,000, instalments
     * of $35,750. Regular: $156,000 less $13,000, $143,000. Quick: $1,356,000 with the associate's, over $400,000; as
     * computed, $119,328 less $300: $119,028; kept $36,972.
     */
    @Test
    void theReportingThresholdLeavesOutExportsTheSimplifiedOneCounts() {
        var comparison = compare(HstRequest.builder()
                .sales(money("1200000"))
                .taxableExpenses(money("100000"))
                .priorSupplies(money("1700000"))
                .priorSuppliesInCanada(money("1400000"))
                .associatedSupplies(money("100000"))
                .associatedSuppliesInCanada(money("50000")));

        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("113000", "13000", "143000"));
        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("1450000"));
        assertThat(reporting.electablePeriods()).containsExactlyInAnyOrder(Period.ANNUAL, Period.MONTHLY);
        assertThat(reporting.netTax()).isEqualTo(money("143000"));
        assertThat(instalments(comparison)).containsExactly(amounts("35750", "35750", "35750", "35750"));
        assertThat(regularLines(comparison)).containsExactly(amounts("156000", "13000", "143000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("1356000", "119328", "300", "119028", "36972"));
    }

    /**
     * $10,000,000 of sales spread evenly and $1,000,000 of taxable expenses; last year $5,000,000 of supplies, all in
     * Canada. The year's threshold amount, $5,000,000, at most $6,000,000: quarterly (s. 245(2)(c)), monthly the one
     * election. The quarters' (s. 249(2)): $2,500,000, $5,000,000, $7,500,000; the fourth's is over $6,000,000, so from
     * it the period is the fiscal month (s. 245(2)(b)(i)). No annual period, so no instalments. Regular: $1,300,000
     * less $130,000, $1,170,000, the net tax. Quick: $11,300,000, over $400,000; as computed, $994,400 less $300:
     * $994,100; kept $305,900. Simplified: over $1,000,000; as computed, $1,130,000 × 13/113 = $130,000, $1,170,000.
     */
    @Test
    void theFourthQuartersThresholdAmountMakesItMonthly() {
        var comparison = compare(HstRequest.builder()
                .sales(money("10000000"))
                .taxableExpenses(money("1000000"))
                .priorSupplies(money("5000000")));

        var reporting = comparison.reporting();
        assertThat(reporting.thresholdAmount()).isEqualTo(money("5000000"));
        assertThat(reporting.period()).isEqualTo(Period.QUARTERLY);
        assertThat(reporting.electablePeriods()).containsExactly(Period.MONTHLY);
        assertThat(reporting.monthlyFromQuarter()).isEqualTo(4);
        assertThat(reporting.returnDueMonthsAfterPeriod()).isEqualTo(1);
        assertThat(reporting.annual()).isNull();
        assertThat(reporting.netTax()).isEqualTo(money("1170000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("1300000", "130000", "1170000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("11300000", "994400", "300", "994100", "305900"));
        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("1130000", "130000", "1170000"));
    }

    // Instalments (ETA s. 237)

    /**
     * $100,000 of sales and $10,000 of taxable expenses; last year's net tax $8,000. Regular: $13,000 less $1,300,
     * $11,700. Quick: 8.8% × $113,000 = $9,944 less $300: $9,644, lower, the year's net tax. Filing annually, the
     * instalment base is the lesser of it and last year's $8,000 (s. 237(2)): four instalments of $2,000.
     */
    @Test
    void theInstalmentBaseIsLastYearsWhereLess() {
        var comparison = compare(HstRequest.builder()
                .sales(money("100000"))
                .taxableExpenses(money("10000"))
                .priorNetTax(money("8000")));

        assertThat(regularLines(comparison)).containsExactly(amounts("13000", "1300", "11700"));
        assertThat(comparison.quick().remittedOnRevenue()).isEqualTo(money("9944"));
        assertThat(comparison.quick().netTax()).isEqualTo(money("9644"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("9644"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(comparison.reporting().annual().returnDueMonthsAfterPeriod()).isEqualTo(3);
        assertThat(instalments(comparison)).containsExactly(amounts("2000", "2000", "2000", "2000"));
    }

    // A small supplier (ETA s. 148)

    /**
     * A business starting in the third calendar quarter of 2025, its taxable supplies with its associate's $10,000,
     * $9,000, $8,000, $3,001, then $30,500 in the third quarter of 2026, the supply that took it over the limit made
     * September 20. To the second quarter of 2026 neither the four quarters before ($0, $10,000, $19,000, $27,000, s.
     * 148(1)) nor its own (s. 148(2)) pass $30,000; the last four ending with each: $10,000, $19,000, $27,000, $30,001.
     * The third quarter of 2026: the four before it, $30,001, are over, so the second quarter's test covered it only
     * through the month after, July: it isn't one from August 1, 2026, before September 20. The last four ending with
     * it: $50,501. No sales or purchases: every method's lines nothing, no instalments.
     */
    @Test
    void theLastFourQuartersEndItBeforeTheQuartersOwnSupplies() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.ZERO)
                .smallSupplier(HstRequest.SmallSupplierQuarters.builder()
                        .fromYear(Year.of(2025))
                        .fromQuarter(3)
                        .quarters(List.of(
                                quarter("8000", "2000"),
                                quarter("6000", "3000"),
                                quarter("7000", "1000"),
                                quarter("3001", "0"),
                                HstRequest.CalendarQuarter.builder()
                                        .taxableSupplies(money("30500"))
                                        .overThresholdOn(day("2026-09-20"))
                                        .build()))
                        .build()));

        var smallSupplier = comparison.smallSupplier();
        assertThat(smallSupplier.smallSupplier()).isFalse();
        assertThat(smallSupplier.notSmallSupplierFrom()).isEqualTo(day("2026-08-01"));
        assertThat(smallSupplier.quarters())
                .extracting(
                        HstComparison.CalendarQuarter::year,
                        HstComparison.CalendarQuarter::quarter,
                        HstComparison.CalendarQuarter::taxableSupplies,
                        HstComparison.CalendarQuarter::lastFourQuarters)
                .containsExactly(
                        tuple(Year.of(2025), 3, money("10000"), money("10000")),
                        tuple(Year.of(2025), 4, money("9000"), money("19000")),
                        tuple(Year.of(2026), 1, money("8000"), money("27000")),
                        tuple(Year.of(2026), 2, money("3001"), money("30001")),
                        tuple(Year.of(2026), 3, money("30500"), money("50501")));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.ZERO);
        assertThat(instalments(comparison)).isEmpty();
    }

    /**
     * A business starting in the fourth calendar quarter of 2025: $9,000 and its associate's $3,000 then, $30,000 and
     * $6,000 in the first of 2026, no day given. The fourth quarter's $12,000 and the none before keep it a small
     * supplier. The first of 2026: the four before, $12,000, aren't over, but its own $36,000 is (s. 148(2)). Spread
     * evenly through its 90 days, $400 a day, over $30,000 first at day 76 (day 75 is $30,000 exactly, not over):
     * March 17, 2026, from which it must be registered (s. 240(1)). The last four ending with each: $12,000, $48,000. No
     * sales or purchases: every method's lines nothing, no instalments.
     */
    @Test
    void theQuartersOwnSuppliesSpreadEvenlyPassTheLimitOnTheirDay() {
        var comparison = compare(HstRequest.builder()
                .sales(Money.ZERO)
                .smallSupplier(HstRequest.SmallSupplierQuarters.builder()
                        .fromYear(Year.of(2025))
                        .fromQuarter(4)
                        .quarters(List.of(quarter("9000", "3000"), quarter("30000", "6000")))
                        .build()));

        var smallSupplier = comparison.smallSupplier();
        assertThat(smallSupplier.smallSupplier()).isFalse();
        assertThat(smallSupplier.notSmallSupplierFrom()).isEqualTo(day("2026-03-17"));
        assertThat(smallSupplier.quarters())
                .extracting(
                        HstComparison.CalendarQuarter::taxableSupplies, HstComparison.CalendarQuarter::lastFourQuarters)
                .containsExactly(tuple(money("12000"), money("12000")), tuple(money("36000"), money("48000")));
        assertThat(comparison.reporting().netTax()).isEqualTo(Money.ZERO);
        assertThat(instalments(comparison)).isEmpty();
    }

    private static HstRequest.CalendarQuarter quarter(String taxableSupplies, String associatedSupplies) {
        return HstRequest.CalendarQuarter.builder()
                .taxableSupplies(money(taxableSupplies))
                .associatedSupplies(money(associatedSupplies))
                .build();
    }
}
