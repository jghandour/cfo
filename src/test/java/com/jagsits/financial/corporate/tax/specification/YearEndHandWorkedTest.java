package com.jagsits.financial.corporate.tax.specification;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CapitalDividendAccountModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxEngine;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.GripModel;
import com.jagsits.financial.common.specification.corporate.InvestmentIncomeModel;
import com.jagsits.financial.common.specification.corporate.PaymentsModel;
import com.jagsits.financial.common.specification.corporate.WindUpModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What the year leaves, worked by hand from the law before the model ran: the instalments and the balance-due day,
 * the business limit shared among members, a wind-up, and next year's opening. An Ontario corporation's calendar 2027
 * with $200,000 of active business income: Part I tax $18,000 (38% less the 10% abatement and the 19% small business
 * deduction).
 */
class YearEndHandWorkedTest implements WithAssertions {

    private static final PaymentsModel.Facts LAST_YEAR = PaymentsModel.Facts.builder()
            .federalTaxLastYear(new BigDecimal("24000"))
            .provincialTaxLastYear(new BigDecimal("6000"))
            .taxableIncomeLastYear(new BigDecimal("200000"))
            .businessLimitLastYear(new BigDecimal("500000"))
            .smallBusinessDeductionLastYear(true)
            .build();

    private static final PaymentsModel.Facts QUARTERLY =
            LAST_YEAR.toBuilder().frequency(PaymentsModel.Frequency.QUARTERLY).build();

    private static CorporateTaxCase year(PaymentsModel.Facts payments) {
        return CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("200000"))
                        .build())
                .payments(payments)
                .build();
    }

    private static PaymentsModel.Lines payments(CorporateTaxCase c) {
        return paymentsOf(CorporateTaxGroup.builder().members(List.of(c)).build())
                .getFirst();
    }

    private static List<PaymentsModel.Lines> paymentsOf(CorporateTaxGroup g) {
        return g.payments(g.file());
    }

    /**
     * Monthly: 1/12 of last year's $24,000 and of Ontario's $6,000, $2,500, on each month's last day, the four that are
     * holidays moved to the next day (Interpretation Act s. 26): January 31 and February 28, 2027 are Sundays,
     * September 30 the National Day for Truth and Reconciliation, October 31 a Sunday.
     */
    @Test
    void monthly() {
        var p = payments(year(
                LAST_YEAR.toBuilder().frequency(PaymentsModel.Frequency.MONTHLY).build()));

        assertThat(p.federalBase()).isEqualByComparingTo("24000");
        assertThat(p.instalment()).isEqualByComparingTo("2500");
        assertThat(p.instalmentDates())
                .extracting(LocalDate::toString)
                .containsExactly(
                        "2027-02-01",
                        "2027-03-01",
                        "2027-03-31",
                        "2027-04-30",
                        "2027-05-31",
                        "2027-06-30",
                        "2027-07-31",
                        "2027-08-31",
                        "2027-10-01",
                        "2027-11-01",
                        "2027-11-30",
                        "2027-12-31");
        // Last year's ended December 31, 2026: two months on is February 28, a Sunday, so it may be paid March 1.
        assertThat(p.lastYearBalanceDueDate()).isEqualTo("2027-02-28");
        assertThat(p.lastYearBalanceDue()).isEqualTo("2027-03-01");
    }

    /**
     * A small-CCPC (taxable income and capital within s. 157(1.2), the deduction claimed) may pay quarterly (s.
     * 157(1.1)), and does: $7,500. Its
     * balance-due day is three months on, March 31, 2028: last year's $200,000 within last year's $500,000 limit.
     */
    @Test
    void quarterly() {
        var p = payments(year(QUARTERLY));

        assertThat(p.qualifiesForQuarterly()).isTrue();
        assertThat(p.instalment()).isEqualByComparingTo("7500");
        assertThat(p.instalmentDates())
                .extracting(LocalDate::toString)
                .containsExactly("2027-03-31", "2027-06-30", "2027-10-01", "2027-12-31");
        assertThat(p.balanceDue()).isEqualTo("2028-03-31");
    }

    /**
     * Last year (2026) claimed no small business deduction, the year before (2025) did, its $200,000 taxable income
     * within its $500,000 limit: s. 248(1) "balance-due day" (d)(i)(A) reads "for the current year or for its preceding
     * taxation year", so 2026's balance was due three months after December 31, 2026: March 31, 2027, a Wednesday. Over
     * its limit, or claimed neither year, two: February 28, a Sunday, so March 1.
     */
    @Test
    void lastYearsBalanceDueDayReadsTheYearBefore() {
        var before = PaymentsModel.YearBeforeLast.builder()
                .taxableIncome(new BigDecimal("200000"))
                .businessLimit(new BigDecimal("500000"))
                .smallBusinessDeductionClaimed(true)
                .build();
        var noneLastYear = LAST_YEAR.toBuilder().smallBusinessDeductionLastYear(false);

        assertThat(payments(year(noneLastYear.yearBeforeLast(before).build())).lastYearBalanceDue())
                .isEqualTo("2027-03-31");
        assertThat(payments(year(noneLastYear
                                .yearBeforeLast(before.toBuilder()
                                        .taxableIncome(new BigDecimal("500000.01"))
                                        .build())
                                .build()))
                        .lastYearBalanceDue())
                .isEqualTo("2027-03-01");
        assertThat(payments(year(noneLastYear
                                .yearBeforeLast(before.toBuilder()
                                        .smallBusinessDeductionClaimed(false)
                                        .build())
                                .build()))
                        .lastYearBalanceDue())
                .isEqualTo("2027-03-01");
    }

    /**
     * A year from March 8: the three-month periods end June 7, September 7 and December 7 and the rest on December 31
     * (s. 157(1.1)(a)); last year ended March 7, so its balance was due May 7.
     */
    @Test
    void aShortYearsQuarters() {
        var p = payments(year(QUARTERLY).toBuilder()
                .taxYearStart(LocalDate.parse("2027-03-08"))
                .build());

        assertThat(p.instalmentDates())
                .extracting(LocalDate::toString)
                .containsExactly("2027-06-07", "2027-09-07", "2027-12-07", "2027-12-31");
        assertThat(p.lastYearBalanceDue()).isEqualTo("2027-05-07");
    }

    /**
     * $30,000 of non-eligible dividends paid this year, the RDTOH $18,000 after last year's $12,000 refund: this year's
     * refund is 38 1/3%, $11,500, and 1/4 of it comes off each federal instalment (s. 157(3.1)(b)): $6,000 − $2,875 +
     * $1,500.
     */
    @Test
    void theYearsRefundLowersEachInstalment() {
        var c = year(QUARTERLY).toBuilder()
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("30000"))
                        .nonEligibleRefundPrior(new BigDecimal("12000"))
                        .taxableDividendsPaid(new BigDecimal("30000"))
                        .build())
                .build();

        assertThat(payments(c).instalment()).isEqualByComparingTo("4625");
    }

    /**
     * Worked by hand from the law before the model ran. Last year ran 250 days, April 26 to December 31, 2026, its tax
     * $24,002 (T2 line 700, a dollar line) and Ontario's $5,999: Reg. 5301(1)'s bases are × 365 ÷ 250, $35,042.92 and
     * $8,758.54. Monthly, 1/12 of each (s. 157(1)(a)(ii); Ontario's s. 116(1) para. 1 ii), the federal less 1/12 of
     * this year's $2,300 refund (s. 157(3)(b); 38 1/3% of $6,000 of non-eligible dividends): the federal $2,920.24333...
     * − $191.66666... = $2,728.57666..., paid $2,728.58, and Ontario's $729.87833..., paid $729.88, each an amount of
     * its own Act at the cent, half up: $3,458.46 on the date. (Each part divided by 12 to 10 places before adding came
     * to $3,458.4549999999, so $3,458.45: each part is exact before it's paid at the cent.) Found by the 20,000-case
     * comparison (a monthly instalment of $22,430.955).
     */
    @Test
    void anInstalmentOnTheHalfCent() {
        var c = year(LAST_YEAR.toBuilder()
                        .frequency(PaymentsModel.Frequency.MONTHLY)
                        .lastYearStart(LocalDate.parse("2026-04-26"))
                        .federalTaxLastYear(new BigDecimal("24002"))
                        .provincialTaxLastYear(new BigDecimal("5999"))
                        .build())
                .toBuilder()
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("30000"))
                        .taxableDividendsPaid(new BigDecimal("6000"))
                        .build())
                .build();

        assertThat(Amounts.cents(requireNonNull(payments(c).instalment()))).isEqualTo("3458.46");
        assertThat(CorporateTaxEngine.compare(
                                CorporateTaxGroup.builder().members(List.of(c)).build())
                        .getFirst())
                .extractingByKey("PAYMENTS.INSTALMENTS")
                .asString()
                .contains(" 3458.46,");
    }

    /**
     * s. 157(3): the amount payable "is deemed to be the amount, if any, by which (a) the amount so payable as
     * determined under that subsection for the month exceeds (b) ... 1/12 of the corporation's dividend refund": two
     * fractions, neither rounded by the Act, their excess paid at the cent. Worked by hand from the law before the model
     * ran: last year a full 2026, its tax $244,600.06 (Reg. 5301(1), 365 days: the base the same), Ontario's nil (no
     * provincial instalment, s. 116(5)); this year's refund 38 1/3% of $12,000 of non-eligible dividends, $4,600.
     * Monthly: $244,600.06 / 12 − $4,600 / 12 = $240,000.06 / 12 = $20,000.005, paid $20,000.01. (Each twelfth taken
     * to 34 digits before the excess came to $20,000.00499..., paid $20,000.00: found by the comparison, a monthly
     * $21,337.875 written $21,337.87.)
     */
    @Test
    void anInstalmentLessTheRefundOnTheHalfCent() {
        var c = year(LAST_YEAR.toBuilder()
                        .frequency(PaymentsModel.Frequency.MONTHLY)
                        .federalTaxLastYear(new BigDecimal("244600.06"))
                        .provincialTaxLastYear(BigDecimal.ZERO)
                        .build())
                .toBuilder()
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("30000"))
                        .taxableDividendsPaid(new BigDecimal("12000"))
                        .build())
                .build();

        assertThat(Amounts.cents(requireNonNull(payments(c).instalment()))).isEqualTo("20000.01");
    }

    /**
     * A base that doesn't terminate, its instalment on the half cent: Reg. 5301(1)'s base is last year's tax
     * "multiplied by the ratio that 365 is of the number of days in that preceding year", a fraction like any other.
     * Worked by hand from the law before the model ran: last year March 7 to December 31, 2026, 300 days, its tax
     * $40,001: the first base $40,001 × 365 / 300 = $48,667.88333...; the second base $6,047; Ontario's nil. s.
     * 157(1)(a)(iii): the first two months 1/12 of $6,047, $503.91666..., paid $503.92; each following month 1/10 of
     * $48,667.88333... − 2 × $503.91666... = $47,660.05, $4,766.005, paid $4,766.01. (The base taken to 34 digits
     * first came to $4,766.00499..., paid $4,766.00: found by the comparison, a monthly $9,276.875.)
     */
    @Test
    void anInstalmentOnTheHalfCentOfABaseThatDoesntTerminate() {
        var c = year(LAST_YEAR.toBuilder()
                .frequency(PaymentsModel.Frequency.MONTHLY)
                .lastYearStart(LocalDate.parse("2026-03-07"))
                .federalTaxLastYear(new BigDecimal("40001"))
                .provincialTaxLastYear(BigDecimal.ZERO)
                .option(PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES)
                .secondInstalmentBase(new BigDecimal("6047"))
                .build());

        assertThat(payments(c).amounts()).extracting(Amounts::cents).startsWith("503.92", "503.92", "4766.01");
    }

    /**
     * Two instalments on each date, each payable under its own Act: s. 157(1)(a)(ii), "pay to the Receiver General ...
     * an amount equal to 1/12 of its first instalment base", and Ontario's s. 116(1) para. 1 ii, "pay to the Ontario
     * Minister ... an amount equal to one-twelfth of its first instalment base", each paid in money at the cent. Worked
     * by hand from the law before the model ran: last year a full 2026, its tax $12,000.06 and Ontario's $6,000.06, the
     * bases the same (Reg. 5301(1), 365 days); monthly, $1,000.005 and $500.005, paid $1,000.01 and $500.01 (half up),
     * $1,500.02 on each date, where their sum rounded once would be $1,500.01.
     */
    @Test
    void eachActsInstalmentAtTheCent() {
        var c = year(LAST_YEAR.toBuilder()
                .frequency(PaymentsModel.Frequency.MONTHLY)
                .federalTaxLastYear(new BigDecimal("12000.06"))
                .provincialTaxLastYear(new BigDecimal("6000.06"))
                .build());

        assertThat(payments(c).instalment()).isEqualByComparingTo("1500.02");
        assertThat(payments(c).figures().get("PAYMENTS.INSTALMENTS"))
                .contains(" 1500.02,")
                .doesNotContain("1500.01");
    }

    /**
     * The base a working figure, made money once in the instalment (A13): last year ran 200 days, June 15 to December
     * 31, 2026, its line 700 $10,007, so Reg. 5301(1)'s base is $10,007 × 365 ÷ 200, $18,262.775, reported $18,262.78;
     * quarterly, 1/4 of it is $4,565.69375, $4,565.69 at the cent (the base written first would give $4,565.70). The
     * province's base nil, its instalments left (Ontario's s. 116(5)). Worked by hand; the model alone (the engine's
     * A13 lands on another branch).
     */
    @Test
    void theBaseIsAWorkingFigure() {
        var p = payments(year(QUARTERLY.toBuilder()
                .lastYearStart(LocalDate.parse("2026-06-15"))
                .federalTaxLastYear(new BigDecimal("10007"))
                .provincialTaxLastYear(BigDecimal.ZERO)
                .build()));

        assertThat(p.federalBase()).isEqualByComparingTo("18262.775");
        assertThat(p.figures()).containsEntry("PAYMENTS.FEDERAL_BASE", "18262.78");
        assertThat(Amounts.cents(requireNonNull(p.instalment()))).isEqualTo("4565.69");
    }

    /**
     * Quarterly, $3,000.00 last year is "equal to or less than $3,000" (s. 157(2.1)(b)): no federal instalments,
     * Ontario's alone.
     * A cent more and the federal ones are due: $750.0025, paid $750.00 beside Ontario's $1,500 (each Act's at the
     * cent).
     */
    @Test
    void theThreshold() {
        assertThat(payments(year(QUARTERLY.toBuilder()
                                .federalTaxLastYear(new BigDecimal("3000.00"))
                                .build()))
                        .instalment())
                .isEqualByComparingTo("1500");
        assertThat(payments(year(QUARTERLY.toBuilder()
                                .federalTaxLastYear(new BigDecimal("3000.01"))
                                .build()))
                        .instalment())
                .isEqualByComparingTo("2250.00");
    }

    /** Reg. 5301(1): a 2028 of 366 days makes 2029's base $36,600 × 365 ÷ 366, $36,500. */
    @Test
    void aLeapYearBefore() {
        var c = year(LAST_YEAR).toBuilder()
                .taxYearStart(LocalDate.parse("2029-01-01"))
                .taxYearEnd(LocalDate.parse("2029-12-31"))
                .build();

        assertThat(PaymentsModel.firstInstalmentBase(c, new BigDecimal("36600")))
                .isEqualByComparingTo("36500");
    }

    /**
     * Last year's taxable income on its business limit is within it ("does not exceed"): three months; a cent over, two
     * (February 29, 2028); no deduction this year or last, two whatever the income.
     */
    @Test
    void theBalanceDueDayAlone() {
        var on = year(LAST_YEAR.toBuilder()
                .taxableIncomeLastYear(new BigDecimal("500000"))
                .build());
        assertThat(payments(on).balanceDue()).isEqualTo("2028-03-31");
        var over = year(LAST_YEAR.toBuilder()
                .taxableIncomeLastYear(new BigDecimal("500000.01"))
                .build());
        assertThat(payments(over).balanceDue()).isEqualTo("2028-02-29");
        var noDeduction = year(LAST_YEAR.toBuilder()
                        .smallBusinessDeductionLastYear(false)
                        .build())
                .toBuilder()
                .statements(CorporateTaxCase.Statements.builder()
                        .interest(new BigDecimal("200000"))
                        .build())
                .build();
        assertThat(payments(noDeduction).balanceDue()).isEqualTo("2028-02-29");
    }

    /**
     * Two associated members, 60% and 40% (Schedule 23): $300,000 and $200,000. Last year's taxable incomes, $300,000
     * and $250,000, against their limits added (s. 248(1) "balance-due day" (d)(i)(C)(II)): $600,000, three months for
     * both; $250,000 each, $500,000, two months.
     */
    @Test
    void associatedMembers() {
        var a = year(LAST_YEAR.toBuilder()
                        .taxableIncomeLastYear(new BigDecimal("300000"))
                        .businessLimitLastYear(new BigDecimal("300000"))
                        .build())
                .toBuilder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("400000"))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .associatedLastYear(true)
                        .agreementShare(new BigDecimal("0.6"))
                        .adjustedAggregateInvestmentIncomeLastYear(new BigDecimal("60000"))
                        .build())
                .build();
        var b = year(LAST_YEAR.toBuilder()
                        .taxableIncomeLastYear(new BigDecimal("250000"))
                        .businessLimitLastYear(new BigDecimal("300000"))
                        .build())
                .toBuilder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("100000"))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .associatedLastYear(true)
                        .agreementShare(new BigDecimal("0.4"))
                        .adjustedAggregateInvestmentIncomeLastYear(new BigDecimal("40000"))
                        .build())
                .build();
        var group = CorporateTaxGroup.builder().members(List.of(a, b)).build();
        var returns = group.file();

        // Line 410 by the agreement; the grind on the group's $100,000 of AAII: 5 × $50,000 ÷ $500,000 of each.
        assertThat(CorporateTaxModel.lines(returns.get(0)))
                .containsEntry("T2.410", "300000.00")
                .containsEntry("T2.426", "150000.00")
                .containsEntry("T2.430", "28500.00");
        assertThat(CorporateTaxModel.lines(returns.get(1)))
                .containsEntry("T2.410", "200000.00")
                .containsEntry("T2.426", "100000.00")
                .containsEntry("T2.430", "19000.00");
        assertThat(paymentsOf(group)).allSatisfy(p -> assertThat(p.balanceDue()).isEqualTo("2028-03-31"));

        var lower = group.toBuilder()
                .members(List.of(
                        a.toBuilder()
                                .payments(a.payments().toBuilder()
                                        .businessLimitLastYear(new BigDecimal("250000"))
                                        .build())
                                .build(),
                        b.toBuilder()
                                .payments(b.payments().toBuilder()
                                        .businessLimitLastYear(new BigDecimal("250000"))
                                        .build())
                                .build()))
                .build();
        assertThat(paymentsOf(lower)).allSatisfy(p -> assertThat(p.balanceDue()).isEqualTo("2028-02-29"));
    }

    /**
     * A holding company winds up at the end of 2027 with $100,000 of cash and investments worth $200,000 that cost
     * $100,000, its shares' paid-up capital $10,000. The $100,000 gain's taxable half: Part I 38% less 10%, $14,000,
     * plus 10 2/3% (line 604, $5,333.33 written $5,333), $19,333; Ontario 11.5%, $5,750; NERDTOH 30 2/3% (line 450,
     * $15,333.33 written $15,333); the CDA the other half, $50,000; no GRIP. The refund is all the NERDTOH (38 1/3% of
     * the dividends is more), so it pays out $300,000 − $25,083 + $15,333: $10,000 of capital back, a $50,000 capital
     * dividend and $230,250.00 not eligible.
     */
    @Test
    void windingUp() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(WindUpModel.Facts.builder()
                        .cash(new BigDecimal("100000"))
                        .investments(new BigDecimal("200000"))
                        .investmentsCostBase(new BigDecimal("100000"))
                        .paidUpCapital(new BigDecimal("10000"))
                        .build())
                .build();

        var lines = CorporateTaxModel.lines(CorporateTaxModel.file(c));

        assertThat(lines)
                .containsEntry("WIND_UP.CAPITAL_GAIN", "100000.00")
                .containsEntry("WIND_UP.PAID_OUT", "290250.00")
                .containsEntry("WIND_UP.PAID_UP_CAPITAL", "10000.00")
                .containsEntry("WIND_UP.CAPITAL_DIVIDEND", "50000.00")
                .containsEntry("WIND_UP.ELIGIBLE_DIVIDEND", "0.00")
                .containsEntry("WIND_UP.NON_ELIGIBLE_DIVIDEND", "230250.00")
                .containsEntry("WIND_UP.DIVIDEND_REFUND", "15333.00")
                .containsEntry("T2.700", "19333.00")
                .containsEntry("T2.784", "15333.00")
                .containsEntry("SCHEDULE_89.430", "0.00");
    }

    /**
     * The same, having paid a $30,000 capital dividend on December 31 before winding up, the day it sells (a case lists
     * a day's dividends after its other events). The account immediately before the dividend counts the sale's $50,000
     * (s. 83(2)(a); s. 89(1) "capital dividend account" (a), the period ending immediately before it), so all of it is a
     * capital dividend, no Part III (s. 184(2)), and the wind-up's capital dividend is the $20,000 left: $10,000 of
     * capital back, a $20,000 capital dividend and $260,250.00 not eligible. Found by the 20,000-case comparison, where
     * the model sold after the day's dividends.
     */
    @Test
    void windingUpAfterACapitalDividendThatDay() {
        var t2 = CorporateTaxModel.file(windingUpPaying(
                CapitalDividendAccountModel.Components.NONE,
                new BigDecimal("100000"),
                new BigDecimal("200000"),
                new BigDecimal("100000")));

        assertThat(t2.schedule89().partIIITax()).isZero();
        assertThat(CorporateTaxModel.lines(t2))
                .containsEntry("WIND_UP.PAID_OUT", "290250.00")
                .containsEntry("WIND_UP.CAPITAL_DIVIDEND", "20000.00")
                .containsEntry("WIND_UP.NON_ELIGIBLE_DIVIDEND", "260250.00")
                .containsEntry("SCHEDULE_89.430", "0.00");
    }

    /**
     * A sale at a loss that day takes the account below its $40,000 of gains: the $100,000 loss's non-allowable half,
     * $50,000, leaves (a) nil ("the amount, if any"), so the whole $30,000 dividend is past the account immediately
     * before it and bears Part III of 3/5, $18,000 (s. 184(2)). Nothing taxable otherwise (the allowable loss has no
     * gain to take), so it pays out $200,000 less the $18,000: $10,000 of capital back and $172,000 not eligible, no
     * capital dividend. Next year opens with the account nil and its gains part at $40,000 − $50,000, −$10,000, which
     * later gains make up first. In the 20,000-case run the model, selling after the dividend, had taken $30,000 off
     * the account as a capital dividend and opened next year below nil.
     */
    @Test
    void windingUpAtALossAfterACapitalDividendThatDay() {
        var t2 = CorporateTaxModel.file(windingUpPaying(
                CapitalDividendAccountModel.Components.NONE.toBuilder()
                        .netGains(new BigDecimal("40000"))
                        .build(),
                new BigDecimal("100000"),
                new BigDecimal("100000"),
                new BigDecimal("200000")));

        assertThat(t2.schedule89().partIIITax()).isEqualByComparingTo("18000");
        assertThat(CorporateTaxModel.lines(t2))
                .containsEntry("WIND_UP.PAID_OUT", "182000.00")
                .containsEntry("WIND_UP.CAPITAL_DIVIDEND", "0.00")
                .containsEntry("WIND_UP.NON_ELIGIBLE_DIVIDEND", "172000.00")
                .containsEntry("OPENING.CDA", "0.00")
                .containsEntry("OPENING.CDA_NET_GAINS", "-10000.00");
    }

    /**
     * A wind-up's refund read from the one year (s. 129(1)(a), F33). A holding company with no income, its GRIP $10,000
     * and its NERDTOH $100,000 at the start of 2027, paid a $10,000 eligible dividend on June 30, then winds up at the
     * year's end paying out $105,000, all a dividend (no paid-up capital, no account), $10,000 of it designated
     * eligible. The payout takes the year's eligible dividends to $20,000 against the pool's $10,000: an excessive
     * designation of $10,000, June's $5,000 share of it (s. 89(1) (a)'s (A − B) × C/A) elected under s. 185.1(2) and
     * the rest taxed at 20%, $1,000 (line 190). Line 465 $15,000, line 460 $115,000: the refund FF 38 1/3% of $100,000,
     * $38,333, all from the NERDTOH; it pays out $67,667 − $1,000 + $38,333. The same year's NERDTOH refunds on June's
     * dividend alone, $10,000 of which $5,000 the election made non-eligible, 38 1/3% of $5,000, $1,917: the payout's
     * part $36,416. A year with no payout worked apart has June's dividend within the pool, nothing elected, and no
     * refund at all, so would give the payout the whole $38,333. Worked by hand from the law; the model ran after.
     */
    @Test
    void windingUpsRefundReadInTheOneYear() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("100000"))
                        .taxableDividendsPaid(new BigDecimal("10000"))
                        .eligibleDividendsPaid(new BigDecimal("10000"))
                        .build())
                .generalRateIncomePool(GripModel.Facts.builder()
                        .gripPrior(new BigDecimal("10000"))
                        .claims(List.of(GripModel.Claim.builder()
                                .date(LocalDate.parse("2027-06-30"))
                                .eligibleDividend(new BigDecimal("10000"))
                                .claimed(new BigDecimal("5000"))
                                .build()))
                        .build())
                .windUp(WindUpModel.Facts.builder()
                        .cash(new BigDecimal("67667"))
                        .fundsDistributed(new BigDecimal("105000"))
                        .eligibleDividendDesignated(new BigDecimal("10000"))
                        .build())
                .build();
        var expected = java.util.Map.of(
                "SCHEDULE_55.180", "5000.00",
                "SCHEDULE_55.190", "1000.00",
                "SCHEDULE_3.460", "115000.00",
                "SCHEDULE_3.465", "15000.00",
                "T2.FF", "38333.00",
                "T2.784", "38333.00",
                "WIND_UP.PAID_OUT", "105000.00",
                "WIND_UP.ELIGIBLE_DIVIDEND", "10000.00",
                "WIND_UP.DIVIDEND_REFUND", "36416.00");

        assertThat(CorporateTaxModel.refusals(c)).isEmpty();
        assertThat(CorporateTaxModel.lines(CorporateTaxModel.file(c))).containsAllEntriesOf(expected);
        var engine = CorporateTaxEngine.compare(
                        CorporateTaxGroup.builder().members(List.of(c)).build())
                .getFirst();
        expected.forEach((line, figure) ->
                assertThat(engine).extractingByKey(line).asString().as(line).isEqualTo(figure));
    }

    private static CorporateTaxCase windingUpPaying(
            CapitalDividendAccountModel.Components opening,
            BigDecimal cash,
            BigDecimal investments,
            BigDecimal costBase) {
        return CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .capitalDividendAccount(CapitalDividendAccountModel.Case.builder()
                        .opening(opening)
                        .events(List.of(CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                .date(LocalDate.parse("2027-12-31"))
                                .amount(new BigDecimal("30000"))
                                .build()))
                        .build())
                .windUp(WindUpModel.Facts.builder()
                        .cash(cash)
                        .investments(investments)
                        .investmentsCostBase(costBase)
                        .paidUpCapital(new BigDecimal("10000"))
                        .build())
                .build();
    }

    /**
     * The same company carrying on: next year opens with its NERDTOH $15,333 (line 545), CDA $50,000 and AAII $50,000, this
     * year's Part I and Ontario tax ($19,333 and $5,750, as above), its taxable income and its whole $500,000 limit (last year's AAII nil), no deduction
     * claimed; a $50,000 business loss carried forward by its year, 2027.
     */
    @Test
    void nextYearsOpening() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("100000"))
                        .build())
                .capitalDividendAccount(CapitalDividendAccountModel.Case.builder()
                        .events(List.of(CapitalDividendAccountModel.Disposition.builder()
                                .date(LocalDate.parse("2027-06-01"))
                                .gain(new BigDecimal("100000"))
                                .taxablePart(new BigDecimal("50000"))
                                .build()))
                        .build())
                .build();

        assertThat(CorporateTaxModel.lines(CorporateTaxModel.file(c)))
                .containsEntry("OPENING.NERDTOH", "15333.00")
                .containsEntry("OPENING.CDA", "50000.00")
                .containsEntry("OPENING.AAII", "50000.00")
                .containsEntry("OPENING.FEDERAL_TAX", "19333.00")
                .containsEntry("OPENING.PROVINCIAL_TAX", "5750.00")
                .containsEntry("OPENING.TAXABLE_INCOME", "50000.00")
                .containsEntry("OPENING.BUSINESS_LIMIT", "500000.00")
                .containsEntry("OPENING.SMALL_BUSINESS_DEDUCTION_CLAIMED", "0.00");

        var loss = CorporateTaxModel.file(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2027-01-01"))
                        .taxYearEnd(LocalDate.parse("2027-12-31"))
                        .statements(CorporateTaxCase.Statements.builder()
                                .businessIncome(new BigDecimal("-50000"))
                                .build())
                        .build())
                .opening();
        assertThat(loss.nonCapitalLosses()).isEqualByComparingTo("50000");
        assertThat(loss.nonCapitalLossesByYear())
                .singleElement()
                .satisfies(v -> assertThat(v.yearsBefore()).isEqualTo(1));
    }

    /**
     * T7B-CORP Appendix 2's year of the wind-up, a year later: the parent's own base $12,000 (no Ontario tax), its
     * subsidiary's $6,000, all its property distributed on July 31 (Reg. 5301(6)(a)). Instalments due through July 31
     * are worked as if (6) didn't apply ((7): the distribution, at the end of July 31, is after their days): seven of
     * $1,000; the five after, 1/12 of $18,000, $1,500 each. The year's base is $18,000.
     */
    @Test
    void theYearOfASubsidiarysDistribution() {
        var parent = year(LAST_YEAR.toBuilder()
                .frequency(PaymentsModel.Frequency.MONTHLY)
                .federalTaxLastYear(new BigDecimal("12000"))
                .provincialTaxLastYear(BigDecimal.ZERO)
                .build());
        var subsidiary = year(LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("6000"))
                .provincialTaxLastYear(BigDecimal.ZERO)
                .build());
        var p = paymentsOf(CorporateTaxGroup.builder()
                        .members(List.of(parent, subsidiary))
                        .distribution(new CorporateTaxGroup.Distribution(0, 1, LocalDate.parse("2027-07-31")))
                        .build())
                .getFirst();

        assertThat(p.federalBase()).isEqualByComparingTo("18000");
        assertThat(p.amounts())
                .extracting(Amounts::cents)
                .containsExactly(
                        "1000.00", "1000.00", "1000.00", "1000.00", "1000.00", "1000.00", "1000.00", "1500.00",
                        "1500.00", "1500.00", "1500.00", "1500.00");
    }

    /**
     * The same year paid by s. 157(1)(a)(iii), worked by hand from the law before the model ran: the parent's second
     * base $14,000, the subsidiary's $5,000 (T7B-CORP Appendix 2). January and February, 1/12 of $14,000, $1,166.67;
     * March to July, (7)'s, as if (6) didn't apply, 1/10 of $12,000 less 2/12 of $14,000, $966.67; August to December,
     * the year's bases (6)(a), (b) make $18,000 and $19,000, 1/10 of "the amount remaining after deducting the amount
     * computed pursuant to this subparagraph in respect of the first two months", 2/12 of $19,000, from $18,000:
     * $1,483.33 (not $1,566.67, what deducting the $2,333.33 the first two months paid would give).
     */
    @Test
    void theYearOfASubsidiarysDistributionByTheSecondBase() {
        var parent = year(LAST_YEAR.toBuilder()
                .frequency(PaymentsModel.Frequency.MONTHLY)
                .option(PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES)
                .federalTaxLastYear(new BigDecimal("12000"))
                .secondInstalmentBase(new BigDecimal("14000"))
                .provincialTaxLastYear(BigDecimal.ZERO)
                .build());
        var subsidiary = year(LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("6000"))
                .secondInstalmentBase(new BigDecimal("5000"))
                .provincialTaxLastYear(BigDecimal.ZERO)
                .build());
        var p = paymentsOf(CorporateTaxGroup.builder()
                        .members(List.of(parent, subsidiary))
                        .distribution(new CorporateTaxGroup.Distribution(0, 1, LocalDate.parse("2027-07-31")))
                        .build())
                .getFirst();

        assertThat(p.amounts())
                .extracting(Amounts::cents)
                .containsExactly(
                        "1166.67", "1166.67", "966.67", "966.67", "966.67", "966.67", "966.67", "1483.33", "1483.33",
                        "1483.33", "1483.33", "1483.33");
    }

    private static final PaymentsModel.Facts NOTHING_LAST_YEAR =
            PaymentsModel.Facts.builder().build();

    private static BigDecimal[] bases(PaymentsModel.Facts facts) {
        var p = payments(year(facts));
        return new BigDecimal[] {p.federalBase(), p.provincialBase()};
    }

    /**
     * Reg. 5301(3): a 2026 from August 1 has 153 days, under 183, so 2027's base is the greater of $15,300 x 365 / 153,
     * $36,500, and its year before of 365 days' $40,000 ($30,000: $36,500); the province's nil or that year's $3,650.
     */
    @Test
    void aShortYearBeforeReadsTheLongerOne() {
        var facts = NOTHING_LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("15300"))
                .lastYearStart(LocalDate.parse("2026-08-01"))
                .longerYear(longer("2025-08-01", new BigDecimal("40000"), new BigDecimal("3650")))
                .build();
        var lower = facts.toBuilder()
                .longerYear(longer("2025-08-01", new BigDecimal("30000"), BigDecimal.ZERO))
                .build();

        assertThat(bases(facts)[0]).isEqualByComparingTo("40000");
        assertThat(bases(facts)[1]).isEqualByComparingTo("3650");
        assertThat(bases(lower)[0]).isEqualByComparingTo("36500");
    }

    /** A year of 365 days from {@code start}, ending the day before last year starts (s. 249(1)). */
    private static PaymentsModel.LongerYear longer(String start, BigDecimal federalTax, BigDecimal provincialTax) {
        LocalDate first = LocalDate.parse(start);
        return new PaymentsModel.LongerYear(first, first.plusDays(364), federalTax, provincialTax);
    }

    /**
     * From July 2 a 2026 has 183 days, not less: (1) alone, $18,300 x 365 / 183; from July 3, 182: the longer year's
     * (July 3, 2025 to July 2, 2026) $50,000 wins. 53 weeks from December 26, 2025 (371 days): $37,100 x 365 / 371.
     */
    @Test
    void theDaysOfTheYearBefore() {
        var of183 = NOTHING_LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("18300"))
                .lastYearStart(LocalDate.parse("2026-07-02"))
                .build();
        var of182 = NOTHING_LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("18200"))
                .lastYearStart(LocalDate.parse("2026-07-03"))
                .longerYear(longer("2025-07-03", new BigDecimal("50000"), BigDecimal.ZERO))
                .build();
        var of371 = NOTHING_LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("37100"))
                .lastYearStart(LocalDate.parse("2025-12-26"))
                .build();

        assertThat(bases(of183)[0]).isEqualByComparingTo("36500");
        assertThat(bases(of182)[0]).isEqualByComparingTo("50000");
        assertThat(bases(of371)[0]).isEqualByComparingTo("36500");
    }

    /**
     * With no start given, last year is a full one (s. 249(1)), twelve consecutive calendar months (Interpretation Act
     * s. 37(1), s. 35(1)) ending the day before: a year from March 1, 2029 follows March 1, 2028 to February 28, 2029,
     * 365 days, so its base is last year's $36,600; one from March 1, 2028 follows March 1, 2027 to February 29, 2028,
     * 366 days: $36,600 x 365 / 366, $36,500.
     */
    @Test
    void aFullYearBeforeAfterALeapFebruary() {
        var facts = NOTHING_LAST_YEAR.toBuilder()
                .federalTaxLastYear(new BigDecimal("36600"))
                .build();

        assertThat(PaymentsModel.firstInstalmentBases(fromMarch1(facts, 2029))[0])
                .isEqualByComparingTo("36600");
        assertThat(PaymentsModel.firstInstalmentBases(fromMarch1(facts, 2028))[0])
                .isEqualByComparingTo("36500");
    }

    /**
     * Next year's opening: a 2027 from July 3 has 182 days, so next year's Reg. 5301(3)(b) reads its last year of more
     * than 182 days: the full year before it, July 3, 2026 to July 2, 2027, with its $24,000 and $6,000; where that
     * year was itself short (from April 1, 2027, 93 days), last year's own longer year. A full 2027 carries none.
     */
    @Test
    void nextYearsLongerYear() {
        var short2027 = year(LAST_YEAR).toBuilder()
                .taxYearStart(LocalDate.parse("2027-07-03"))
                .build();
        var afterAShortOne = short2027.toBuilder()
                .payments(LAST_YEAR.toBuilder()
                        .lastYearStart(LocalDate.parse("2027-04-01"))
                        .longerYear(longer("2026-04-01", new BigDecimal("40000"), new BigDecimal("3650")))
                        .build())
                .build();

        assertThat(PaymentsModel.nextOpening(short2027))
                .containsEntry("OPENING.TAX_YEAR_START", "2027-07-03")
                .containsEntry("OPENING.LAST_YEAR_OF_MORE_THAN_182_DAYS", "2026-07-03 2027-07-02 24000.00 6000.00");
        assertThat(PaymentsModel.nextOpening(afterAShortOne))
                .containsEntry("OPENING.LAST_YEAR_OF_MORE_THAN_182_DAYS", "2026-04-01 2027-03-31 40000.00 3650.00");
        assertThat(PaymentsModel.nextOpening(year(LAST_YEAR)))
                .containsEntry("OPENING.TAX_YEAR_START", "2027-01-01")
                .containsEntry("OPENING.LAST_YEAR_OF_MORE_THAN_182_DAYS", "none");
    }

    /** A year from March 1 of {@code year}, twelve months to the end of February. */
    private static CorporateTaxCase fromMarch1(PaymentsModel.Facts facts, int year) {
        var start = LocalDate.of(year, 3, 1);
        return year(facts).toBuilder()
                .taxYearStart(start)
                .taxYearEnd(start.plusYears(1).minusDays(1))
                .build();
    }

    /**
     * Reg. 5301(6)(c)'s complete months from the year's first day: a 2026 from February 15 has two by a distribution on
     * April 20 (to March 14 and April 14), 2/12 of the subsidiary's $12,000. A full year from March 15, 2026 has eleven
     * by February 20, 2027, and twelve by March 14, 2027, the month ending that day complete at its end.
     */
    @Test
    void completeMonthsFromTheYearsFirstDay() {
        var facts = NOTHING_LAST_YEAR.toBuilder()
                .lastYearStart(LocalDate.parse("2026-02-15"))
                .subsidiaryDistributed(LocalDate.parse("2026-04-20"))
                .subsidiaryFirstInstalmentBase(new BigDecimal("12000"))
                .build();
        var fromMarch15 = NOTHING_LAST_YEAR.toBuilder()
                .subsidiaryDistributed(LocalDate.parse("2027-02-20"))
                .subsidiaryFirstInstalmentBase(new BigDecimal("12000"))
                .build();
        var onItsLastDay = fromMarch15.toBuilder()
                .subsidiaryDistributed(LocalDate.parse("2027-03-14"))
                .build();

        assertThat(bases(facts)[0]).isEqualByComparingTo("2000");
        assertThat(PaymentsModel.firstInstalmentBases(fromMarch15(fromMarch15))[0])
                .isEqualByComparingTo("11000");
        assertThat(PaymentsModel.firstInstalmentBases(fromMarch15(onItsLastDay))[0])
                .isEqualByComparingTo("12000");
    }

    /**
     * T2 page 9 without the Part III tax (s. 184(2): paid "at the time of the election", on no line of the return). The
     * calendar 2027 corporation pays a capital dividend of $10,000 on June 1 with its account nil: the whole is the
     * excess, Part III $6,000 (3/5). Line 770: Part I $18,000 and Ontario's $4,400 (11.5% less the small business
     * deduction's 9.3% after June 30, 2026, on $200,000), $22,400; 784 nil (no taxable dividend); its monthly
     * instalments on last year's $24,000 and $6,000 pay $30,000 (840), so 890 $30,000 and the balance (A minus B)
     * -$7,600, a refund. The next opening owes that balance and, apart, the $6,000; next year pays both on this year's
     * balance-due day: -$7,600 + $6,000 = -$1,600.
     */
    @Test
    void thePartIIITaxIsOutOfTheBalance() {
        var c = year(LAST_YEAR).toBuilder()
                .capitalDividendAccount(CapitalDividendAccountModel.Case.builder()
                        .events(List.of(CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                .date(LocalDate.parse("2027-06-01"))
                                .amount(new BigDecimal("10000"))
                                .build()))
                        .build())
                .build();
        var g = CorporateTaxGroup.builder().members(List.of(c)).build();
        var t2 = g.file().getFirst();
        var p = paymentsOf(g).getFirst();

        assertThat(t2.schedule89().partIIITax()).isEqualByComparingTo("6000");
        assertThat(CorporateTaxModel.lines(t2))
                .containsEntry("T2.700", "18000.00")
                .containsEntry("T2.760", "4400.00")
                .containsEntry("T2.770", "22400.00")
                .containsEntry("T2.784", "0.00");
        assertThat(p.figures())
                .containsEntry("T2.840", "30000.00")
                .containsEntry("T2.890", "30000.00")
                .containsEntry("PAYMENTS.BALANCE", "-7600.00");
        assertThat(PaymentsModel.nextOpeningOwing(t2, p))
                .containsEntry("OPENING.TAX_OWING", "-7600.00")
                .containsEntry("OPENING.PART_III_TAX_OWING", "6000.00");
        var next = payments(year(LAST_YEAR.toBuilder()
                .taxOwingLastYear(new BigDecimal("-7600"))
                .partIIITaxOwingLastYear(new BigDecimal("6000"))
                .build()));
        assertThat(next.figures()).containsEntry("PAYMENTS.LAST_YEAR_BALANCE", "-1600.00");
    }

    /** A year from March 15, 2027, the one before it the full year from March 15, 2026. */
    private static CorporateTaxCase fromMarch15(PaymentsModel.Facts facts) {
        return year(facts).toBuilder()
                .taxYearStart(LocalDate.parse("2027-03-15"))
                .taxYearEnd(LocalDate.parse("2028-03-14"))
                .build();
    }
}
