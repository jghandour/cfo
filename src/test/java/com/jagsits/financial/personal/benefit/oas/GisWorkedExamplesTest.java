package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.benefit.oas.OasTestUtils.calculateGis;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.Benefit;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.Eligibility;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.GisResponse;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.Subsection;
import com.jagsits.financial.personal.benefit.oas.GisRequest.EstimatedIncome;
import com.jagsits.financial.personal.benefit.oas.GisRequest.EstimatedIncome.Event;
import com.jagsits.financial.personal.benefit.oas.GisRequest.PersonalInformation;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The GIS calculator at whole cases worked by hand from the law before the engine ran, each with its working: the income
 * for the GIS (OAS Act s. 2 "income"), the supplement and its top-up (s. 12, 12.1) at ESDC's 2026 quarters, the
 * Allowances (s. 19, 21, 22), a statement of estimated income (s. 14), the eligibility the facts give (s. 11(7), 19, 21)
 * and Ontario's top-up (its Guaranteed Annual Income Act). Each asserts the figures its working gives.
 *
 * <p>ESDC's 2026 maximums, which the workings start from: the single base $937.00, $937.94, $949.20 and $962.49 a
 * quarter and its top-up $171.74, $171.91, $173.97 and $176.41; with a spouse on OAS or the Allowance $618.74, $619.36,
 * $626.79 and $635.57, and $48.67, $48.72, $49.30 and $49.99. Off the base, $1 a full $2 of the month's income (s. 12);
 * off the top-up, a quarter of each full $4 of it past $2,000 a year (s. 12.1). GAINS $90 a month to June 2026, $92 from
 * July, less $0.50 a full $24 (Ontario's Act s. 2(4)).
 */
class GisWorkedExamplesTest implements WithAssertions {

    private static YearMonth month(String month) {
        return YearMonth.parse(month);
    }

    private static GisAmounts gis(String base, String topUp) {
        return GisAmounts.builder().base(money(base)).topUp(money(topUp)).build();
    }

    private static AllowanceAmounts allowance(String base, String topUp) {
        return AllowanceAmounts.builder().base(money(base)).topUp(money(topUp)).build();
    }

    private static Money gains(GisResponse response) {
        return response.findProvincialSupplement().orElseThrow().annual();
    }

    private static GisCalculator.Estimate estimate(
            Subsection subsection, String from, String pension, String employment, String baseYear, String income) {
        var first = month(from);
        return GisCalculator.Estimate.builder()
                .subsection(subsection)
                .year(Year.from(first))
                .from(first)
                .pensionIncome(money(pension))
                .employmentIncome(money(employment))
                .baseYearIncome(money(baseYear))
                .income(money(income))
                .build();
    }

    private static ProvincialGisSupplement.Estimate ontarioEstimate(
            String provision, int year, String from, String income, String employment) {
        return ProvincialGisSupplement.Estimate.builder()
                .provision(provision)
                .year(Year.of(year))
                .from(month(from))
                .income(money(income))
                .employmentIncome(money(employment))
                .build();
    }

    private static EstimatedIncome.EstimatedIncomeBuilder statement(Event event, String month, String pension) {
        return EstimatedIncome.builder()
                .event(event)
                .month(month(month))
                .pensionIncome(money(pension))
                .otherEmploymentIncome(Money.ZERO);
    }

    // The income for the GIS (s. 2 "income")

    /**
     * A single pensioner asks October 2026 with the base year's return in place of its income: net income $20,000, OAS
     * $9,000, net federal supplements $1,000, a $100 unused dividend tax credit, $6,000 of employment income with $100
     * of EI premiums, $300 of base and $50 of enhanced CPP contributions.
     *
     * <p>Employment income less the employee's EI and CPP ((a)(ii), (iii)): $5,550. The income: $20,000 − $9,000 −
     * $1,000 ((c)(i)) − 3 × $100 ((d)) − $450 = $9,250. The exemption (b.1): $5,000 + half of $550 = $5,275; $3,975
     * counted. A month: $331.25, $330 in $2 steps, $165 off the base; the top-up ($3,975 − $2,000) ÷ 12 = $164.58,
     * $164, a quarter $41. GAINS: 165 full $24, $82.50 off. Q1 $772.00 and $130.74; Q2 $772.94, $130.91; Q3 $784.20,
     * $132.97; Q4 $797.49, $135.41; GAINS $7.50 to June, $9.50 from July. The year: $9,379.89 and $1,590.09; GAINS
     * $102.
     */
    @Test
    void theIncomeIsWorkedOutFromTheBaseYearsReturn() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-10"))
                .baseYearReturn(GisRequest.BaseYearReturn.builder()
                        .netIncome(money("20000"))
                        .oasPension(money("9000"))
                        .netFederalSupplements(money("1000"))
                        .unusedDividendTaxCredit(money("100"))
                        .employmentIncome(money("6000"))
                        .eiPremiums(money("100"))
                        .cppContributions(money("300"))
                        .enhancedCppContributions(money("50"))
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("3975"));
        assertThat(response.employmentExemption()).isEqualTo(money("5275"));
        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("772.00", "130.74"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("772.94", "130.91"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("784.20", "132.97"));
        assertThat(response.monthly()).isEqualTo(gis("797.49", "135.41"));
        assertThat(response.annual()).isEqualTo(gis("9379.89", "1590.09"));
        assertThat(response.month(month("2026-01")).provincialSupplement()).isEqualTo(money("7.50"));
        assertThat(response.month(month("2026-10")).provincialSupplement()).isEqualTo(money("9.50"));
        assertThat(gains(response)).isEqualTo(money("102"));
    }

    /**
     * A single pensioner asks for 2026 (its January) on $12,000, $9,000 of it employment: the exemption (b.1) the first
     * $5,000 and half the rest, $7,000; $5,000 counted. $416 a month, $208 off the base: $937.00 − $208 = $729.00; the
     * top-up $248 a month past the $2,000 exemption, a quarter $62: $171.74 − $62 = $109.74.
     */
    @Test
    void theEmploymentExemptionIsTheFirstFiveThousandAndHalfTheRest() {
        var response = calculateGis(GisRequest.builder()
                .year(Year.of(2026))
                .income(money("12000"))
                .employmentIncome(money("9000"))
                .build());

        assertThat(response.employmentExemption()).isEqualTo(money("7000"));
        assertThat(response.countedIncome()).isEqualTo(money("5000"));
        assertThat(response.monthly()).isEqualTo(gis("729.00", "109.74"));
    }

    /**
     * August 2026 on $12,000 for the period from July, January to June on the other base year's $6,000 (the period
     * before). August: $1,000 a month, $500 off the base: $949.20 − $500 = $449.20, the top-up gone ($832 past the
     * $2,000 exemption, a quarter $208). January: $250 off, $937.00 − $250 = $687.00, the top-up $171.74 − $83 =
     * $88.74.
     */
    @Test
    void theOtherBenefitYearReadsItsOwnBaseYear() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-08"))
                .income(money("12000"))
                .otherBaseYear(GisRequest.BaseYearIncome.builder()
                        .income(money("6000"))
                        .build())
                .build());

        assertThat(response.monthly()).isEqualTo(gis("449.20", "0"));
        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("687.00", "88.74"));
    }

    // The supplement (s. 12, 12.1)

    /**
     * A single pensioner with 20 of the 40 years of residence and no income. A partial pensioner's GIS is (A − B) × C −
     * D/2 (s. 12(5)): A the maximum supplement and the full monthly pension, B their own pension, as paid, to the cent
     * (OAS Regulations s. 7). January: 20/40 of $742.31 = $371.155, paid $371.16: $937.00 + $742.31 − $371.16 =
     * $1,308.15, the top-up $171.74 in full. October: $962.49 + $762.50 − $381.25 = $1,343.74, the top-up $176.41.
     */
    @Test
    void aPartialPensionersSupplementAddsThePensionTheyDontGet() {
        var response = calculateGis(GisRequest.builder()
                .year(Year.of(2026))
                .month(month("2026-10"))
                .income(Money.ZERO)
                .residencyYears(20)
                .build());

        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("1308.15", "171.74"));
        assertThat(response.monthly()).isEqualTo(gis("1343.74", "176.41"));
    }

    /**
     * October 2026, a pensioner whose spouse is on the Allowance, joint income $10,000 ($6,000 and $4,000). The
     * pensioner's GIS is the supplement equivalent, s. 12's $635.57, the top-up gone ($248 a month past $4,000, a
     * quarter $62 past $49.99). The Allowance $635.57 + ($762.50, the maximum pension, − 3/4 of $832: s. 22(3)) =
     * $774.07.
     */
    @Test
    void aSpouseOnTheAllowanceIsPaidOnTheCouplesIncome() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-10"))
                .spouse(GisRequest.Spouse.RECEIVES_ALLOWANCE)
                .income(money("6000"))
                .spouseIncome(money("4000"))
                .build());

        assertThat(response.monthly()).isEqualTo(gis("635.57", "0"));
        assertThat(response.findSpouseAllowance().orElseThrow().monthly()).isEqualTo(allowance("774.07", "0"));
    }

    // Recovering (Ontario's Act s. 8)

    /**
     * A single pensioner with no income, asked from January 2026: GAINS's maximum each month, $90 to June, $92 from
     * July. Two of the province's recoveries outstanding, oldest first: $2,000 to begin by June 2025, begun, which s.
     * 8(2)(b) lets go on past its limit; and $100 to begin by June 2026, not begun. The month's increment goes to the
     * older first: January to June each $90 to the first, nothing left for the second, which isn't begun by June 2026
     * and lapses (s. 8(2)); July to December each $92 to the first. The year withholds $1,092 of the first's $2,000:
     * $908 left of it, the second dropped, nothing federal.
     */
    @Test
    void aRecoveryNotBegunLapsesAndOneBegunGoesOn() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .recovering(GisRequest.Recovering.builder()
                        .provincial(List.of(
                                GisRequest.ProvincialRecovery.builder()
                                        .amount(money("2000"))
                                        .deductionBy(month("2025-06"))
                                        .begun(true)
                                        .build(),
                                GisRequest.ProvincialRecovery.builder()
                                        .amount(money("100"))
                                        .deductionBy(month("2026-06"))
                                        .build()))
                        .build())
                .build());

        assertThat(response.month(month("2026-06")).withheld()).isEqualTo(withheldOfTheTopUp("90"));
        assertThat(response.month(month("2026-07")).withheld()).isEqualTo(withheldOfTheTopUp("92"));
        assertThat(response.findRecovering())
                .contains(GisRequest.Recovering.builder()
                        .federal(Money.ZERO)
                        .provincial(List.of(GisRequest.ProvincialRecovery.builder()
                                .amount(money("908"))
                                .deductionBy(month("2025-06"))
                                .begun(true)
                                .build()))
                        .build());
    }

    private static GisCalculator.Withheld withheldOfTheTopUp(String provincial) {
        return GisCalculator.Withheld.NONE.toBuilder()
                .provincialSupplement(money(provincial))
                .build();
    }

    // A statement of estimated income (s. 14)

    /**
     * A single pensioner asks October 2026 with the base year's (2025's) return: net income $30,000, OAS $9,000,
     * $15,000 of employment income with $200 of EI premiums, $700 of base and $100 of enhanced CPP contributions, $4,000
     * of pension income. She retired in August 2026; her statement gives the pension income received September to
     * December, $2,000, and leaves the base year's part to the return.
     *
     * <p>The base year's income: employment $15,000 − $1,000; $30,000 − $9,000 ((c)(i)) − $1,000 = $20,000; the
     * exemption $5,000 + half of $9,000 = $9,500; $10,500 counted. (c), as though no employment and no pension income:
     * $11,100 − $9,000 = $2,100. (a) $2,000 ÷ 4 × 12 = $6,000; (b) nil. The estimate $8,100, from September (s.
     * 14(2), (7)(a)).
     *
     * <p>On $10,500: $874 a month in $2 steps, $437 off: $500.00 (Q1), $500.94 (Q2), $512.20 (July, August); the top-up
     * past every quarter's. On $8,100: $674, $337 off: September $612.20, October to December $625.49; the top-up $508,
     * $127: $46.97, $49.41. The year: $6,515.89 and $195.20. GAINS on the base year's $10,500: none.
     */
    @Test
    void aRetirementInThePeriodTakesTheBaseYearsPartFromTheReturn() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-10"))
                .baseYearReturn(GisRequest.BaseYearReturn.builder()
                        .netIncome(money("30000"))
                        .netIncomeWithoutEmploymentBusinessOrPension(money("11100"))
                        .oasPension(money("9000"))
                        .employmentIncome(money("15000"))
                        .eiPremiums(money("200"))
                        .cppContributions(money("700"))
                        .enhancedCppContributions(money("100"))
                        .pensionIncome(money("4000"))
                        .build())
                .estimatedIncome(
                        statement(Event.CEASED_EMPLOYMENT, "2026-08", "2000").build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("10500"));
        assertThat(response.employmentExemption()).isEqualTo(money("9500"));
        assertThat(response.findEstimatedIncome())
                .contains(estimate(Subsection.S14_2, "2026-09", "6000", "0", "2100", "8100"));
        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("500.00", "0"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("500.94", "0"));
        assertThat(response.month(month("2026-08")).gis()).isEqualTo(gis("512.20", "0"));
        assertThat(response.month(month("2026-09")).gis()).isEqualTo(gis("612.20", "46.97"));
        assertThat(response.monthly()).isEqualTo(gis("625.49", "49.41"));
        assertThat(response.annual()).isEqualTo(gis("6515.89", "195.20"));
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /**
     * A single pensioner asks October 2026 (payment period July 2026 to June 2027, base year 2025: $30,000, $25,000 of
     * it employment). She retired in August 2026, so s. 14(2): (a) the pension received after August, $2,000, ÷ 4 × 12
     * = $6,000, (b) none, (c) $1,000: $7,000, from September (s. 14(7)(a)). The base year's: the exemption $5,000 + half
     * of the next $10,000 = $10,000, $20,000 counted.
     *
     * <p>January to August on $20,000: $833 off, $104.00 (Q1), $104.94 (Q2), $116.20 (July, August), the top-up gone.
     * September on $7,000: $582 a month in $2 steps, $291 off: $658.20; the top-up $416 in $4 steps, a quarter $104:
     * $69.97. October to December $671.49 and $72.41. The year: $3,531.89 and $287.20. GAINS none: $7,000 takes $0.50
     * for each of 291 full $24, past its $92.
     */
    @Test
    void aRetirementInThePeriodAppliesFromTheMonthAfter() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-10"))
                .income(money("30000"))
                .employmentIncome(money("25000"))
                .estimatedIncome(statement(Event.CEASED_EMPLOYMENT, "2026-08", "2000")
                        .otherBaseYearIncome(money("1000"))
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("20000"));
        assertThat(response.employmentExemption()).isEqualTo(money("10000"));
        assertThat(response.findEstimatedIncome())
                .contains(estimate(Subsection.S14_2, "2026-09", "6000", "0", "1000", "7000"));
        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("104.00", "0"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("104.94", "0"));
        assertThat(response.month(month("2026-08")).gis()).isEqualTo(gis("116.20", "0"));
        assertThat(response.month(month("2026-09")).gis()).isEqualTo(gis("658.20", "69.97"));
        assertThat(response.monthly()).isEqualTo(gis("671.49", "72.41"));
        assertThat(response.annual()).isEqualTo(gis("3531.89", "287.20"));
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /**
     * A single pensioner asks February 2026 (payment period July 2025 to June 2026, base year 2024: $30,000, $25,000 of
     * it employment). He retired in December 2025, so s. 14(3): the estimate is for 2026, (a) all its pension income
     * $9,000, not annualized, (b) none, (c) $600: $9,600, from January 2026 (s. 14(7)(a)).
     *
     * <p>January to June: $400 off, $537.00 (Q1) and $537.94 (Q2); the top-up $632 a month, a quarter $158: $13.74 and
     * $13.91. July to December, the next period, on the base year's $20,000 counted: $833 off, $116.20 (Q3) and $129.49
     * (Q4), no top-up. The year: $3,961.89 and $82.95. GAINS none ($9,600: 400 steps of $0.50 past $90).
     */
    @Test
    void aRetirementInDecemberEstimatesTheNextYearFromJanuary() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-02"))
                .income(money("30000"))
                .employmentIncome(money("25000"))
                .estimatedIncome(statement(Event.CEASED_EMPLOYMENT, "2025-12", "9000")
                        .otherBaseYearIncome(money("600"))
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("20000"));
        assertThat(response.employmentExemption()).isEqualTo(money("10000"));
        assertThat(response.findEstimatedIncome())
                .contains(estimate(Subsection.S14_3, "2026-01", "9000", "0", "600", "9600"));
        assertThat(response.monthly()).isEqualTo(gis("537.00", "13.74"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("537.94", "13.91"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("116.20", "0"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("129.49", "0"));
        assertThat(response.annual()).isEqualTo(gis("3961.89", "82.95"));
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /**
     * A single pensioner asks August 2026 (payment period July 2026 to June 2027, base year 2025: $40,000 of business
     * income). She stopped her business in March 2026, before the period and after the last calendar year ending before
     * it, so s. 14(5)(b): for 2026, (a) the pension received April to December, $4,500, ÷ 9 × 12 = $6,000, (b) none,
     * (c) nil: $6,000, from the period's first month (s. 14(7) is for s. 14(2) to (4) only).
     *
     * <p>January to June on $40,000: the exemption $10,000, $30,000 counted, $1,250 off: none. July to December: $250
     * off, $699.20 (Q3) and $712.49 (Q4); the top-up $332, $83: $90.97 and $93.41. The year: $4,235.07 and $553.14.
     * GAINS none.
     */
    @Test
    void aBusinessStoppedBeforeThePeriodAppliesFromItsStart() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-08"))
                .income(money("40000"))
                .employmentIncome(money("40000"))
                .estimatedIncome(statement(Event.CEASED_BUSINESS, "2026-03", "4500")
                        .otherBaseYearIncome(Money.ZERO)
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("30000"));
        assertThat(response.employmentExemption()).isEqualTo(money("10000"));
        assertThat(response.findEstimatedIncome())
                .contains(estimate(Subsection.S14_5_B, "2026-07", "6000", "0", "0", "6000"));
        assertThat(response.month(month("2026-06")).gis()).isEqualTo(gis("0", "0"));
        assertThat(response.monthly()).isEqualTo(gis("699.20", "90.97"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("712.49", "93.41"));
        assertThat(response.annual()).isEqualTo(gis("4235.07", "553.14"));
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /**
     * A single pensioner asks November 2026 (base year 2025: $20,000, no employment). A pension stopped in September
     * 2026, in the period, so s. 14(4): (a) the pension received September to December, $1,200, ÷ 4 × 12 = $3,600, (b)
     * all 2026's employment income, $1,100 of pay less its EI premiums $16.40 and CPP contributions $59.50 and $24.10:
     * $1,000, (c) $400: $5,000, $1,000 of it employment, all exempt: $4,000 counted, from September (s. 14(7)(b)).
     *
     * <p>January to August on $20,000: $833 off, $104.00, $104.94, $116.20, no top-up. September: $166 off, $783.20; the
     * top-up $164, $41: $132.97. October to December $796.49 and $135.41. The year: $4,031.89 and $539.20.
     *
     * <p>GAINS on Ontario's own statement (its Act s. 6(3), (6)(b), 7(2), 1(1) "defined income"): the private pension's
     * loss in the fiscal year estimates 2026, (a) $1,000 of employment and $400 of other income, plus (b) the defined
     * income received September to December, $7,951.34, ÷ 4 × 12 = $23,854.02: $25,254.02 from September, $1,000 of it
     * employment. $24,254.02 counted, 1,010 full $24, $505 off its $92: none, as on the base year's $20,000 before.
     */
    @Test
    void aPensionLostInThePeriodAppliesFromItsMonth() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-11"))
                .income(money("20000"))
                .estimatedIncome(statement(Event.PENSION_REDUCED, "2026-09", "1200")
                        .otherEmploymentIncome(money("1100"))
                        .eiPremiums(money("16.40"))
                        .cppContributions(money("59.50"))
                        .enhancedCppContributions(money("24.10"))
                        .otherBaseYearIncome(money("400"))
                        .build())
                .provincialEstimatedIncome(OntarioEstimatedIncome.builder()
                        .event(Event.PENSION_REDUCED)
                        .month(month("2026-09"))
                        .employmentIncome(money("1000"))
                        .otherIncome(money("400"))
                        .definedIncome(money("7951.34"))
                        .privatePensionLoss(true)
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("20000"));
        assertThat(response.employmentExemption()).isEqualTo(Money.ZERO);
        assertThat(response.findEstimatedIncome())
                .contains(estimate(Subsection.S14_4, "2026-09", "3600", "1000", "400", "5000"));
        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("104.00", "0"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("104.94", "0"));
        assertThat(response.month(month("2026-08")).gis()).isEqualTo(gis("116.20", "0"));
        assertThat(response.month(month("2026-09")).gis()).isEqualTo(gis("783.20", "132.97"));
        assertThat(response.monthly()).isEqualTo(gis("796.49", "135.41"));
        assertThat(response.annual()).isEqualTo(gis("4031.89", "539.20"));
        assertThat(response.provincialEstimatedIncome())
                .isEqualTo(ontarioEstimate("6(3)", 2026, "2026-09", "25254.02", "1000"));
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /**
     * A pensioner whose spouse receives OAS asks October 2026 (base year 2025: hers $4,000, his $16,000). His pension
     * stopped in May 2025, in the base year, so his statement is s. 14(6)(a): for 2026, (a) all its pension income
     * $3,000, (b) none, (c) $1,000: $4,000, from July 2026.
     *
     * <p>January to June on $20,000 together: ÷ 24, $832, $416 off: $202.74 (Q1), $203.36 (Q2); the top-up past its
     * $48.67. July to December on $8,000: $166 off: $460.79 (Q3), $469.57 (Q4); the top-up $164, $41: $8.30, $8.99. The
     * year: $4,009.38 and $51.87.
     *
     * <p>GAINS on Ontario's own statement (its Act s. 6(5)(a), 7(2)): the private pension's loss in the base calendar
     * year deems his whole 2026 income, $3,000 of defined income and $1,000 other, $4,000, his base year's from July.
     * July to December, s. 2(4)(b): $8,000, 166 full $48, $83 off: $9.00 a month, $54. January to June on $20,000: none.
     */
    @Test
    void aSpousesPensionLostInTheBaseYearAppliesFromThePeriodsStart() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-10"))
                .spouse(GisRequest.Spouse.RECEIVES_OAS)
                .income(money("4000"))
                .spouseIncome(money("16000"))
                .spouseEstimatedIncome(statement(Event.PENSION_REDUCED, "2025-05", "3000")
                        .otherBaseYearIncome(money("1000"))
                        .build())
                .spouseProvincialEstimatedIncome(OntarioEstimatedIncome.builder()
                        .event(Event.PENSION_REDUCED)
                        .month(month("2025-05"))
                        .otherIncome(money("1000"))
                        .definedIncome(money("3000"))
                        .privatePensionLoss(true)
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("20000"));
        assertThat(response.findSpouseEstimatedIncome())
                .contains(estimate(Subsection.S14_6_A, "2026-07", "3000", "0", "1000", "4000"));
        assertThat(response.month(month("2026-01")).gis()).isEqualTo(gis("202.74", "0"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("203.36", "0"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("460.79", "8.30"));
        assertThat(response.monthly()).isEqualTo(gis("469.57", "8.99"));
        assertThat(response.annual()).isEqualTo(gis("4009.38", "51.87"));
        assertThat(response.spouseProvincialEstimatedIncome())
                .isEqualTo(ontarioEstimate("6(5)(a)", 2026, "2026-07", "4000", "0"));
        assertThat(response.month(month("2026-06")).provincialSupplement()).isEqualTo(Money.ZERO);
        assertThat(response.month(month("2026-10")).provincialSupplement()).isEqualTo(money("9.00"));
        assertThat(gains(response)).isEqualTo(money("54"));
    }

    // Ontario's statement of estimated income (its Guaranteed Annual Income Act s. 6)

    /**
     * A single pensioner asks February 2027 (fiscal year July 2026 to June 2027, base year 2025: a $30,000 salary,
     * $20,000 after the employment exemption), the salary ended in December 2026. She files Ontario's statement alone.
     * December 2026 is in the fiscal year, so s. 6(2): for 2026, (a) $600 of other income, plus (b) the defined income
     * received after December, nothing: $600, her base year's from January 2027 (s. 6(6)(a)). January to June 2027, s.
     * 2(4)(a): 25 full $24, $12.50 off the $92: $79.50 a month. July to December on $20,000: none. The year: $477.
     */
    @Test
    void ontariosStatementAloneAppliesFromTheMonthAfterTheCessation() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2027-02"))
                .income(money("30000"))
                .employmentIncome(money("30000"))
                .provincialEstimatedIncome(OntarioEstimatedIncome.builder()
                        .event(Event.CEASED_EMPLOYMENT)
                        .month(month("2026-12"))
                        .otherIncome(money("600"))
                        .build())
                .build());

        assertThat(response.provincialEstimatedIncome())
                .isEqualTo(ontarioEstimate("6(2)", 2026, "2027-01", "600", "0"));
        assertThat(response.findProvincialSupplement().orElseThrow().monthly()).isEqualTo(money("79.50"));
        assertThat(response.month(month("2027-07")).provincialSupplement()).isEqualTo(Money.ZERO);
        assertThat(gains(response)).isEqualTo(money("477"));
    }

    /**
     * A pensioner (base year 2025: $4,000) whose spouse has no pension asks October 2026. The spouse's $30,000 salary
     * ($20,000 after the exemption) ended in May 2026; their statement's Ontario part gives 2026's income without that
     * employment and without defined income, $500. May is in the previous fiscal year's last three months, so s.
     * 6(4)(b) deems $500 the spouse's base year's income for the whole fiscal year from July 2026. July to December, s.
     * 2(4)(c): the couple's $4,500 less 12 × the OAS pension to an unmarried person ($751.97 × 12, $762.50 × 12):
     * nothing over, the $92 in full, $552. January to June on $24,000 less $8,907.72 or $8,916.60: 314 full $48, $157
     * off the $90: none.
     */
    @Test
    void aSpousesRetirementInThePreviousFiscalYearsLastQuarterIsDeemedTheBaseYears() {
        var response = calculateGis(spouseRetired("2026-05").toBuilder()
                .spouseProvincialEstimatedIncome(OntarioEstimatedIncome.builder()
                        .event(Event.CEASED_EMPLOYMENT)
                        .month(month("2026-05"))
                        .otherIncome(money("500"))
                        .build())
                .build());

        assertThat(response.spouseProvincialEstimatedIncome())
                .isEqualTo(ontarioEstimate("6(4)(b)", 2026, "2026-07", "500", "0"));
        assertThat(response.month(month("2026-06")).provincialSupplement()).isEqualTo(Money.ZERO);
        assertThat(response.month(month("2026-07")).provincialSupplement()).isEqualTo(money("92"));
        assertThat(gains(response)).isEqualTo(money("552"));
    }

    /**
     * The same with the salary ending in February 2026: in none of s. 6's windows for the fiscal year July 2026 to June
     * 2027 (not in it, s. 6(2), (3); not in the base calendar year, (4)(a); not in April to June 2026, (4)(b)), so no
     * Ontario statement, and GAINS reads the base year's incomes: $24,000 less $9,023.64 or $9,150, 312 or 309 full $48,
     * $156 or $154.50 off the $92: none all year.
     */
    @Test
    void aSpousesRetirementInNoneOfOntariosWindowsLeavesTheBaseYear() {
        var response = calculateGis(spouseRetired("2026-02"));

        assertThat(response.spouseProvincialEstimatedIncome()).isNull();
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /** A pensioner with $4,000 whose spouse without a pension retired from a $30,000 salary, filing s. 14(5)(b). */
    private static GisRequest spouseRetired(String month) {
        return GisRequest.builder()
                .month(month("2026-10"))
                .spouse(GisRequest.Spouse.WITHOUT_OAS)
                .income(money("4000"))
                .spouseIncome(money("30000"))
                .spouseEmploymentIncome(money("30000"))
                .spouseEstimatedIncome(statement(Event.CEASED_EMPLOYMENT, month, "0")
                        .otherBaseYearIncome(money("500"))
                        .build())
                .build();
    }

    // The Allowance from the facts (s. 19, 22, 23; OAS Regulations s. 12)

    /** Sam, born on the day given, with no pension. */
    private static PersonalInformation.PersonalInformationBuilder sam(String birthDate) {
        return PersonalInformation.builder().birthDate(day(birthDate));
    }

    /** Alex, Sam's spouse, a pensioner since March 2020 with a supplement payable. */
    private static PersonalInformation alexAPensioner() {
        return PersonalInformation.builder()
                .birthDate(day("1955-02-01"))
                .oasPensionFrom(month("2020-03"))
                .build();
    }

    /** January 2026, nil incomes, Sam the applicant and Alex the pensioner. */
    private static GisResponse allowanceFor(PersonalInformation.PersonalInformationBuilder sam) {
        return calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(sam.build())
                .spouseInformation(alexAPensioner())
                .build());
    }

    private static PeriodAbroad ceasedToReside(String from, String to) {
        return PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(day(from))
                .to(day(to))
                .build();
    }

    private static PeriodAbroad ceasedToReside(String from) {
        return PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(day(from))
                .build();
    }

    /** Each month's benefit as the facts give it, January to December. */
    private static List<Benefit> benefits(GisResponse response) {
        return response.months().stream()
                .map(m -> m.findEligibility().map(Eligibility::benefit).orElse(Benefit.NONE))
                .toList();
    }

    /** The benefit from the first month to the last, none in the year's other months. */
    private static List<Benefit> paid(Benefit benefit, int first, int last) {
        return IntStream.rangeClosed(1, 12)
                .mapToObj(m -> m >= first && m <= last ? benefit : Benefit.NONE)
                .toList();
    }

    private static AllowanceAmounts allowanceIn(GisResponse response, String month) {
        return response.month(month(month)).findAllowance().orElse(AllowanceAmounts.NONE);
    }

    private static AllowanceAmounts allowanceForTheYear(GisResponse response) {
        return response.findAllowance().orElseThrow().annual();
    }

    /**
     * Sam, born 1965-03-10, 15 years' residence at 65, ceased to reside in Canada on 2024-09-01 and came back on
     * 2026-04-20. Ten years: from 2026-04-20 to the 65th birthday Sam resides 3 years, 10 months and 18 days, the rest,
     * 406 days, before leaving: ten years from 2023-07-23. s. 19(1)(c), under twenty years: resident the day before
     * approval. On the 60th birthday's eve Sam was abroad, so first entitled the day after coming back, 2026-04-21
     * (Regulations s. 12(2)(c)): paid from May (s. 23(1)). At nil joint income, the Allowance's maximum (s. 22(3),
     * 22.1(2); ESDC's Table 5): May and June $1,362.41 and $48.72; July to September $1,378.76 and $49.30; October to
     * December $1,398.07 and $49.99. The year: $11,055.31 and $395.31. January to April nil; no GIS or GAINS.
     */
    @Test
    void anAllowanceUnderTwentyYearsWaitsForTheReturnToCanada() {
        var response = allowanceFor(sam("1965-03-10")
                .residencyYears(15)
                .periodsAbroad(List.of(ceasedToReside("2024-09-01", "2026-04-20"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE, 5, 12));
        assertThat(allowanceIn(response, "2026-05")).isEqualTo(allowance("1362.41", "48.72"));
        assertThat(allowanceIn(response, "2026-07")).isEqualTo(allowance("1378.76", "49.30"));
        assertThat(allowanceIn(response, "2026-10")).isEqualTo(allowance("1398.07", "49.99"));
        assertThat(allowanceForTheYear(response)).isEqualTo(allowance("11055.31", "395.31"));
        assertThat(response.annual()).isEqualTo(GisAmounts.NONE);
        assertThat(gains(response)).isEqualTo(Money.ZERO);
    }

    /**
     * Sam, born 1964-07-15, forty years' residence, the application received on 2026-03-10: its approval is effective
     * the latest of a year before, 2025-03-10, the 60th birthday and the day Sam became entitled (Regulations s.
     * 12(2)), March 10, 2025, so paid from April 2025: every month of 2026 at the Allowance's maximum, January to March
     * $1,361.05 and $48.67. The year: $16,500.87 and $590.04.
     */
    @Test
    void anApplicationReachesBackAYearBeforeItsReceipt() {
        var response = allowanceFor(sam("1964-07-15").allowanceApplicationReceived(day("2026-03-10")));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE, 1, 12));
        assertThat(response.findAllowance().orElseThrow().monthly()).isEqualTo(allowance("1361.05", "48.67"));
        assertThat(allowanceForTheYear(response)).isEqualTo(allowance("16500.87", "590.04"));
    }

    /**
     * Sam, born 1964-07-15, 15 years' residence at 65, ceased to reside on 2025-09-01 and came back on 2026-02-01; the
     * application received on 2026-12-10. Ten years from 2024-02-13. A year before receipt, 2025-12-10, Sam isn't
     * entitled (s. 19(1)(c): abroad the day before); entitled from the day after coming back, 2026-02-02: approved then,
     * paid from March (s. 23(1)). s. 19(6)(c) bars no month (October to January four months). March $1,361.05 and
     * $48.67. The year: $13,778.77 and $492.70; January and February nil.
     */
    @Test
    void anApplicationReceivedLaterIsApprovedOnTheDayAfterTheReturn() {
        var response = allowanceFor(sam("1964-07-15")
                .residencyYears(15)
                .allowanceApplicationReceived(day("2026-12-10"))
                .periodsAbroad(List.of(ceasedToReside("2025-09-01", "2026-02-01"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE, 3, 12));
        assertThat(allowanceIn(response, "2026-03")).isEqualTo(allowance("1361.05", "48.67"));
        assertThat(allowanceForTheYear(response)).isEqualTo(allowance("13778.77", "492.70"));
    }

    /**
     * Sam, born 1963-01-10, 15 years' residence, ceases to reside on 2026-01-15; the application approved in February
     * 2026, effective February 1, its eve January 31, when Sam wasn't resident: s. 19(1)(c) under 20 years, none any
     * month.
     */
    @Test
    void anApplicationApprovedAbroadUnderTwentyYearsPaysNothing() {
        var response = allowanceFor(sam("1963-01-10")
                .residencyYears(15)
                .allowanceApproved(month("2026-02"))
                .periodsAbroad(List.of(ceasedToReside("2026-01-15"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.NONE, 1, 12));
        assertThat(response.findAllowance()).isEmpty();
    }

    /**
     * The same with 25 years' residence: s. 19(1)(c)'s residence the day before approval isn't needed with 20. Approved
     * in February, paid from March (s. 23(1)) until s. 19(6)(c): outside Canada six consecutive months after leaving,
     * January not counted, February to July, so none from August. March $1,361.05 and $48.67, July $1,378.76 and
     * $49.30. The year: $6,827.04 and $244.13.
     */
    @Test
    void anApplicationApprovedAbroadWithTwentyYearsPaysUntilSixMonthsAway() {
        var response = allowanceFor(sam("1963-01-10")
                .residencyYears(25)
                .allowanceApproved(month("2026-02"))
                .periodsAbroad(List.of(ceasedToReside("2026-01-15"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE, 3, 7));
        assertThat(allowanceIn(response, "2026-03")).isEqualTo(allowance("1361.05", "48.67"));
        assertThat(allowanceIn(response, "2026-07")).isEqualTo(allowance("1378.76", "49.30"));
        assertThat(allowanceForTheYear(response)).isEqualTo(allowance("6827.04", "244.13"));
    }

    /**
     * Sam, born 1964-07-15, 14 years' residence by the 65th birthday (2029-07-15), no periods abroad; the application
     * approved in July 2025, effective July 1, 2025. s. 19(1)(c): ten years' residence "prior to the day on which their
     * application is approved"; on July 1, 2025 Sam has 9 years, 11 months and 16 days, so the approved application
     * pays nothing, though ten years are reached later that month.
     */
    @Test
    void anApplicationApprovedBeforeTenYearsPaysNothing() {
        var response = allowanceFor(sam("1964-07-15").residencyYears(14).allowanceApproved(month("2025-07")));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.NONE, 1, 12));
        assertThat(response.findAllowance()).isEmpty();
        assertThat(response.annual()).isEqualTo(GisAmounts.NONE);
    }

    /**
     * Sam, born 1961-05-10, turns 65 on 2026-05-10, the OAS pension from June; Alex paid the pension since March 2020.
     * Nil incomes. January to May the Allowance (s. 19(5): it ceases at the end of the 65th birthday's month) at its
     * maximum: January to March $1,361.05 and $48.67, April and May $1,362.41 and $48.72; $7,051.42 the year. From June
     * Sam's pension is paid: s. 12(1)(b)(ii)'s rate at nil income, the couple's maximum, June $619.36 and $48.72, July
     * to September $626.79 and $49.30, October to December $635.57 and $49.99; the year $4,406.44 and $346.59. GAINS
     * (Ontario's Act s. 2(4)(b)): $90 for June, $92 from July, $642.
     */
    @Test
    void theAllowanceEndsAt65AndTheSupplementFollows() {
        var response = allowanceFor(sam("1961-05-10").oasPensionFrom(month("2026-06")));

        assertThat(benefits(response).subList(0, 5)).containsOnly(Benefit.ALLOWANCE);
        assertThat(benefits(response).subList(5, 12)).containsOnly(Benefit.GIS);
        assertThat(response.findAllowance().orElseThrow().monthly()).isEqualTo(allowance("1361.05", "48.67"));
        assertThat(allowanceIn(response, "2026-05")).isEqualTo(allowance("1362.41", "48.72"));
        assertThat(allowanceForTheYear(response).total()).isEqualTo(money("7051.42"));
        assertThat(response.monthly()).isEqualTo(GisAmounts.NONE);
        assertThat(response.month(month("2026-06")).gis()).isEqualTo(gis("619.36", "48.72"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("626.79", "49.30"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("635.57", "49.99"));
        assertThat(response.annual()).isEqualTo(gis("4406.44", "346.59"));
        assertThat(response.month(month("2026-06")).provincialSupplement()).isEqualTo(money("90"));
        assertThat(gains(response)).isEqualTo(money("642"));
    }

    /**
     * Sam, born 1964-07-15, forty years' residence, the application approved in March 2026: s. 23(1), payment "shall
     * commence in the first month after the application therefor has been approved", so none January to March and the
     * Allowance from April at its maximum: April to June $1,362.41 and $48.72, July to September $1,378.76 and $49.30,
     * October to December $1,398.07 and $49.99. The year: $12,417.72 and $444.03.
     */
    @Test
    void theAllowanceIsPaidFromTheMonthAfterApproval() {
        var response = allowanceFor(sam("1964-07-15").allowanceApproved(month("2026-03")));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE, 4, 12));
        assertThat(allowanceIn(response, "2026-04")).isEqualTo(allowance("1362.41", "48.72"));
        assertThat(allowanceIn(response, "2026-07")).isEqualTo(allowance("1378.76", "49.30"));
        assertThat(allowanceIn(response, "2026-10")).isEqualTo(allowance("1398.07", "49.99"));
        assertThat(allowanceForTheYear(response)).isEqualTo(allowance("12417.72", "444.03"));
    }

    /**
     * Sam, born 1963-01-10, 15 years' residence, ceases to reside on 2026-05-10, never back; Alex, born 1961-05-20, the
     * OAS pension from June 2026. s. 19(1) asks the spouse of a pensioner, one whose application has been approved (s.
     * 2): Alex's approval is effective no earlier than the 65th birthday (Regulations s. 5(1)(d), (2)(b), (3)), May 20,
     * 2026. s. 19(1)(c), under twenty years: resident the day before, May 19, and Sam ceased on May 10, so is never
     * entitled. (Alex's approval taken as May 1 would have paid Sam June to November.)
     */
    @Test
    void theSpousesApprovalIsEffectiveOnTheirBirthday() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(sam("1963-01-10")
                        .residencyYears(15)
                        .periodsAbroad(List.of(ceasedToReside("2026-05-10")))
                        .build())
                .spouseInformation(PersonalInformation.builder()
                        .birthDate(day("1961-05-20"))
                        .oasPensionFrom(month("2026-06"))
                        .build())
                .build());

        assertThat(benefits(response)).isEqualTo(paid(Benefit.NONE, 1, 12));
        assertThat(response.findAllowance()).isEmpty();
    }

    /**
     * Sam, born 1966-06-15, 12 years' residence at 65, ceased to reside on 1990-01-01 and came back on 2024-06-15. The
     * residence on a day is the 12 at 65 less the time Sam resides between it and the 65th birthday: seven years from
     * 2024-06-15, so five before leaving and ten reached on 2029-06-15. No Allowance in 2026, though Sam is 60 from
     * June. (The 12 taken as had by the day Sam ceased to reside would have paid from July 2026.)
     */
    @Test
    void theTenYearsAreCountedBackFromTheResidenceAt65() {
        var response = allowanceFor(sam("1966-06-15")
                .residencyYears(12)
                .periodsAbroad(List.of(ceasedToReside("1990-01-01", "2024-06-15"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.NONE, 1, 12));
        assertThat(response.findAllowance()).isEmpty();
    }

    /**
     * Sam, born 1962-04-10, 11 years' residence by the 65th birthday (2027-04-10), no approval given: taken as made in
     * time, effective the latest of the 60th birthday and the day Sam became entitled (Regulations s. 12(2)(b), (c)):
     * ten years reached a year before 65, on 2026-04-10, resident the day before. Paid from May (s. 23(1)): May and June
     * $1,362.41 and $48.72, July to September $1,378.76 and $49.30, October to December $1,398.07 and $49.99. The year:
     * $11,055.31 and $395.31.
     */
    @Test
    void anApplicationInTimeIsApprovedOnReachingTenYears() {
        var response = allowanceFor(sam("1962-04-10").residencyYears(11));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE, 5, 12));
        assertThat(allowanceIn(response, "2026-05")).isEqualTo(allowance("1362.41", "48.72"));
        assertThat(allowanceIn(response, "2026-07")).isEqualTo(allowance("1378.76", "49.30"));
        assertThat(allowanceIn(response, "2026-10")).isEqualTo(allowance("1398.07", "49.99"));
        assertThat(allowanceForTheYear(response)).isEqualTo(allowance("11055.31", "395.31"));
    }

    // The supplement from the facts (s. 11(7), 12(6), 12.1; Ontario's Act s. 2(1), (4))

    /** Alex, born 1955-02-01, a pensioner since March 2020 with forty years' residence. */
    private static PersonalInformation.PersonalInformationBuilder alex() {
        return PersonalInformation.builder().birthDate(day("1955-02-01")).oasPensionFrom(month("2020-03"));
    }

    /** January 2026, nil income, Alex single. */
    private static GisResponse supplementFor(PersonalInformation.PersonalInformationBuilder alex) {
        return calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(alex.build())
                .build());
    }

    private static List<Money> gainsByMonth(GisResponse response) {
        return response.months().stream()
                .map(GisCalculator.GisMonth::provincialSupplement)
                .toList();
    }

    /** The amount from the first month to the last, none in the year's other months. */
    private static List<Money> gainsPaid(String amount, int first, int last) {
        return IntStream.rangeClosed(1, 12)
                .mapToObj(m -> m >= first && m <= last ? money(amount) : Money.ZERO)
                .toList();
    }

    /**
     * Alex, single, nil income, ceases to reside in Canada on 2026-03-10 for good (the pension isn't suspended, s.
     * 9(3), (4)). s. 11(7)(d): no supplement for a month throughout which Alex doesn't reside in Canada, having ceased to
     * six months before it began: October is the first, so none October to December. At nil income: January to March
     * $937.00 and $171.74, July to September $949.20 and $173.97; the year $8,472.42 and $1,552.86. GAINS needs residence
     * in Ontario (its Act s. 2(1)(b)): a month begun after March 10 has none, so January to March, $90 each, $270.
     */
    @Test
    void theSupplementStopsSixMonthsAfterCeasingToReside() {
        var response = supplementFor(alex().periodsAbroad(List.of(ceasedToReside("2026-03-10"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.GIS, 1, 9));
        assertThat(response.monthly()).isEqualTo(gis("937.00", "171.74"));
        assertThat(response.month(month("2026-09")).gis()).isEqualTo(gis("949.20", "173.97"));
        assertThat(response.annual()).isEqualTo(gis("8472.42", "1552.86"));
        assertThat(gainsByMonth(response)).isEqualTo(gainsPaid("90", 1, 3));
        assertThat(gains(response)).isEqualTo(money("270"));
    }

    /**
     * Alex ceases to reside on 2026-02-01, the first of the month. s. 11(7)(d): August 1 is six months after, so none
     * from August (s. 11(7)(c) would bar from September). At nil income to July: the year $6,574.02 and $1,204.92. GAINS:
     * February begins on the day Alex ceases to reside, so from February none, though the GIS is paid to July: January
     * $90, the year $90.
     */
    @Test
    void ceasingToResideOnTheFirstCountsThatMonth() {
        var response = supplementFor(alex().periodsAbroad(List.of(ceasedToReside("2026-02-01"))));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.GIS, 1, 7));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("949.20", "173.97"));
        assertThat(response.annual()).isEqualTo(gis("6574.02", "1204.92"));
        assertThat(gainsByMonth(response)).isEqualTo(gainsPaid("90", 1, 1));
        assertThat(gains(response)).isEqualTo(money("90"));
    }

    /**
     * Alex a pensioner since March 2020, Sam, the spouse, born 1956-04-01, a pensioner since May 2021; base year incomes
     * $1,000 and $2,000. s. 12(6)(b): 1/24 of the couple's income, $3,000 counted: $125, $124 in $2 steps, $62 off the
     * base; the top-up's C nil (under $4,000, s. 12.1(2)). January to March $556.74 and $48.67, April to June $557.36
     * and $48.72, July to September $564.79 and $49.30, October to December $573.57 and $49.99; the year $6,757.38 and
     * $590.04. GAINS (Ontario's Act s. 2(4)(b)): $0.50 for every full $48 of $3,000, $31: $59 to June, $61 from July,
     * $720.
     */
    @Test
    void aCouplesIncomeIsCountedTogether() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(money("1000"))
                .spouseIncome(money("2000"))
                .personalInformation(alex().build())
                .spouseInformation(PersonalInformation.builder()
                        .birthDate(day("1956-04-01"))
                        .oasPensionFrom(month("2021-05"))
                        .build())
                .build());

        assertThat(response.countedIncome()).isEqualTo(money("3000"));
        assertThat(response.employmentExemption()).isEqualTo(Money.ZERO);
        assertThat(response.monthly()).isEqualTo(gis("556.74", "48.67"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("557.36", "48.72"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("564.79", "49.30"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("573.57", "49.99"));
        assertThat(response.annual()).isEqualTo(gis("6757.38", "590.04"));
        assertThat(response.month(month("2026-01")).provincialSupplement()).isEqualTo(money("59"));
        assertThat(response.month(month("2026-07")).provincialSupplement()).isEqualTo(money("61"));
        assertThat(gains(response)).isEqualTo(money("720"));
    }

    /**
     * Alex's pension suspended April to June 2026 (s. 9). s. 11(7)(b): no supplement for a month for which no pension
     * may be paid, nor GAINS. At nil income: January to March $937.00 and $171.74, July to September $949.20 and
     * $173.97, October to December $962.49 and $176.41; the year $8,546.07 and $1,566.36. GAINS $90 January to March,
     * $92 July to December, $822.
     */
    @Test
    void noSupplementForAMonthThePensionIsSuspended() {
        var response = supplementFor(alex().oasSuspensions(List.of(OasEstimate.Suspension.builder()
                .from(month("2026-04"))
                .until(month("2026-06"))
                .build())));

        assertThat(response.month(month("2026-04")).gis()).isEqualTo(GisAmounts.NONE);
        assertThat(response.month(month("2026-06")).gis()).isEqualTo(GisAmounts.NONE);
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("949.20", "173.97"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("962.49", "176.41"));
        assertThat(response.annual()).isEqualTo(gis("8546.07", "1566.36"));
        assertThat(response.month(month("2026-05")).provincialSupplement()).isEqualTo(Money.ZERO);
        assertThat(gains(response)).isEqualTo(money("822"));
    }

    /**
     * Alex outside Canada from 2026-02-10 to 2026-11-05 while still residing here, the pension not suspended (s. 9(1),
     * (2): twenty years' residence). s. 11(7)(c): no supplement for a month throughout which Alex is absent, having been
     * outside Canada six consecutive months before it, February not counted: March to August the six, so none for
     * September and October; November isn't a month throughout which Alex is absent. At nil income the year $9,448.20
     * and $1,731.71. GAINS for each month the GIS is paid (still resident in Ontario): $908.
     */
    @Test
    void anAbsenceBarsTheMonthsAfterSixAwayUntilTheReturn() {
        var response = supplementFor(alex().periodsAbroad(List.of(PeriodAbroad.builder()
                .type(PeriodAbroad.Type.ABSENT)
                .from(day("2026-02-10"))
                .to(day("2026-11-05"))
                .build())));

        assertThat(response.month(month("2026-08")).gis()).isEqualTo(gis("949.20", "173.97"));
        assertThat(response.month(month("2026-09")).gis()).isEqualTo(GisAmounts.NONE);
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(GisAmounts.NONE);
        assertThat(response.month(month("2026-11")).gis()).isEqualTo(gis("962.49", "176.41"));
        assertThat(response.annual()).isEqualTo(gis("9448.20", "1731.71"));
        assertThat(response.month(month("2026-09")).provincialSupplement()).isEqualTo(Money.ZERO);
        assertThat(gains(response)).isEqualTo(money("908"));
    }

    /**
     * Sam, born 1964-06-01, no pension, ten years' residence; Alex, a pensioner, dies on 2026-06-15. Nil incomes.
     * January to June Sam is paid the Allowance (s. 19(1), (6)(b)), to the end of the month of the death (s. 19(5)), at
     * its maximum: $1,361.05 and $48.67 to March, $1,362.41 and $48.72 April to June, $8,462.55 the year. From July Sam
     * is a survivor (s. 2, 21(6)), 60 to 64: the Allowance for the Survivor on Sam's nil income (s. 22(4), 22.1(3)), the
     * pension equivalent plus the survivor's supplement equivalent and the single top-up: July to September $751.97 +
     * $776.40 = $1,528.37 and $173.97, October to December $762.50 + $787.27 = $1,549.77 and $176.41; the year $9,234.42
     * and $1,051.14.
     */
    @Test
    void theAllowanceForTheSurvivorFollowsThePensionersDeath() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(sam("1964-06-01").build())
                .spouseInformation(alexAPensioner().withDateOfDeath(day("2026-06-15")))
                .build());

        assertThat(benefits(response).subList(0, 6)).containsOnly(Benefit.ALLOWANCE);
        assertThat(benefits(response).subList(6, 12)).containsOnly(Benefit.ALLOWANCE_FOR_THE_SURVIVOR);
        assertThat(response.findAllowance().orElseThrow().monthly()).isEqualTo(allowance("1361.05", "48.67"));
        assertThat(allowanceIn(response, "2026-06")).isEqualTo(allowance("1362.41", "48.72"));
        assertThat(allowanceForTheYear(response).total()).isEqualTo(money("8462.55"));
        assertThat(survivorAllowanceIn(response, "2026-07")).isEqualTo(allowance("1528.37", "173.97"));
        assertThat(survivorAllowanceIn(response, "2026-10")).isEqualTo(allowance("1549.77", "176.41"));
        assertThat(response.findSurvivorAllowance().orElseThrow().annual()).isEqualTo(allowance("9234.42", "1051.14"));
    }

    private static AllowanceAmounts survivorAllowanceIn(GisResponse response, String month) {
        return response.month(month(month)).findSurvivorAllowance().orElse(AllowanceAmounts.NONE);
    }

    /**
     * Alex, born 1953-04-26, a pensioner since May 2018; Sam, the spouse, born 1964-03-05, no pension, the Allowance
     * approved in September 2026, paid from October (s. 23(1)). Nil incomes.
     *
     * <p>January to June (the period July 2025 to June 2026): no benefit may be paid to Sam for any month of the
     * period, so Alex is s. 12(1)(a)'s pensioner, the single maximum, with s. 12.1(1)(b)'s top-up: $937.00 and $171.74,
     * $937.94 and $171.91. July to September (the period from July 2026): the Allowance may be paid to Sam for October
     * to December, months of this period, so s. 12.1(1)'s C has no words for Alex and no top-up is determined: $949.20
     * alone. October to December: Sam is paid the Allowance at its maximum, $1,398.07 and $49.99, and Alex at s. 22(2)'s
     * rate, $635.57 and $49.99. The year: the GIS $10,379.13 and $1,180.92, the spouse's Allowance $4,194.21 and
     * $149.97. GAINS (Ontario's Act s. 2(4)(c)): $90 to June, $92 from July, $1,092.
     */
    @Test
    void noTopUpWhileTheSpouseMayBePaidLaterInThePeriod() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(PersonalInformation.builder()
                        .birthDate(day("1953-04-26"))
                        .oasPensionFrom(month("2018-05"))
                        .build())
                .spouseInformation(
                        sam("1964-03-05").allowanceApproved(month("2026-09")).build())
                .build());

        assertThat(response.months().stream()
                        .map(m -> m.findEligibility().orElseThrow().spouseBenefitInPeriod())
                        .toList())
                .isEqualTo(IntStream.rangeClosed(1, 12).mapToObj(m -> m >= 7).toList());
        assertThat(response.monthly()).isEqualTo(gis("937.00", "171.74"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("937.94", "171.91"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("949.20", "0"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("635.57", "49.99"));
        assertThat(response.month(month("2026-10")).spouseAllowance()).isEqualTo(allowance("1398.07", "49.99"));
        assertThat(response.annual()).isEqualTo(gis("10379.13", "1180.92"));
        assertThat(response.findSpouseAllowance().orElseThrow().annual()).isEqualTo(allowance("4194.21", "149.97"));
        assertThat(gains(response)).isEqualTo(money("1092"));
    }

    /**
     * Alex a pensioner; Sam, the spouse, born 1964-06-01, no pension, ten years' residence, dies on 2026-06-15. Nil
     * incomes. January to June Sam is paid the Allowance (s. 19(1)) to the end of the month of the death (s. 19(5)):
     * $1,409.72 a month to March, $1,411.13 April to June, $8,462.55 the year; Alex's GIS at s. 22(2)'s rate, the
     * couple's maximum, $618.74 and $48.67, then $619.36 and $48.72. From July Alex has no spouse (s. 15(7.1)): the
     * single maximum, $949.20 and $173.97, then $962.49 and $176.41. The year: 3 × ($618.74 + $619.36 + $949.20 +
     * $962.49) = $9,449.37 and 3 × ($48.67 + $48.72 + $173.97 + $176.41) = $1,343.31. GAINS the maximum, $90 to June
     * (s. 2(4)(c)), $92 single from July, $1,092. January to June each month says a benefit may be paid to the spouse
     * for another month of the period.
     */
    @Test
    void aSpouseOnTheAllowanceDiesAndThePensionerIsSingleFromTheMonthAfter() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(alex().build())
                .spouseInformation(
                        sam("1964-06-01").dateOfDeath(day("2026-06-15")).build())
                .build());

        assertThat(response.months().stream()
                        .map(m -> m.findEligibility().orElseThrow().spouseBenefitInPeriod())
                        .toList())
                .isEqualTo(IntStream.rangeClosed(1, 12).mapToObj(m -> m <= 6).toList());
        assertThat(spouseAllowanceIn(response, "2026-01").total()).isEqualTo(money("1409.72"));
        assertThat(spouseAllowanceIn(response, "2026-06").total()).isEqualTo(money("1411.13"));
        assertThat(spouseAllowanceIn(response, "2026-07")).isEqualTo(AllowanceAmounts.NONE);
        assertThat(response.findSpouseAllowance().orElseThrow().annual().total())
                .isEqualTo(money("8462.55"));
        assertThat(response.monthly()).isEqualTo(gis("618.74", "48.67"));
        assertThat(response.month(month("2026-06")).gis()).isEqualTo(gis("619.36", "48.72"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("949.20", "173.97"));
        assertThat(response.month(month("2026-10")).gis()).isEqualTo(gis("962.49", "176.41"));
        assertThat(response.annual()).isEqualTo(gis("9449.37", "1343.31"));
        assertThat(gainsByMonth(response).subList(0, 6)).containsOnly(money("90"));
        assertThat(gainsByMonth(response).subList(6, 12)).containsOnly(money("92"));
        assertThat(gains(response)).isEqualTo(money("1092"));
    }

    private static AllowanceAmounts spouseAllowanceIn(GisResponse response, String month) {
        return response.month(month(month)).findSpouseAllowance().orElse(AllowanceAmounts.NONE);
    }

    /**
     * December 2026. Alex a pensioner; Sam, the spouse, born 1962-02-20, ceased to reside in Canada on 2025-08-15, the
     * OAS pension due from March 2027, dies on 2026-11-26. Nil incomes.
     *
     * <p>January and February: Sam's Allowance (s. 19(6)(c): September to February the six months outside Canada) at
     * $1,361.05 and $48.67; Alex's GIS at s. 22(2)'s rate, $618.74 and $48.67. March to June the Allowance is barred, so
     * Alex is paid at the rate for a spouse without a pension (s. 22(5)), the single base, March $937.00, April to June
     * $937.94, no top-up: an Allowance was paid for months of the period, so s. 12.1(1)'s C has no words. July to
     * November: s. 8(3), the pension ceases with the month of death, so none may ever be paid to Sam; on June 30 Alex had
     * a spouse to whom no benefit may be paid for any month of the period: s. 12.1(1)(b)'s top-up in full, $949.20 and
     * $173.97, then $962.49 and $176.41. December, single (s. 15(7.1)): $962.49 and $176.41. The year: $10,723.37 and
     * $1,148.48; the spouse's Allowance $2,722.10 and $97.34, none in December. GAINS (Ontario's Act s. 2(4)(c), then
     * (a)) $90 to June, $92 from July, $1,092.
     */
    @Test
    void aSpouseWhoDiesBeforeTheirPensionIsOneToWhomNoBenefitMayBePaid() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2026-12"))
                .income(Money.ZERO)
                .personalInformation(alex().build())
                .spouseInformation(sam("1962-02-20")
                        .dateOfDeath(day("2026-11-26"))
                        .oasPensionFrom(month("2027-03"))
                        .periodsAbroad(List.of(ceasedToReside("2025-08-15")))
                        .build())
                .build());

        assertThat(response.month(month("2026-02")).gis()).isEqualTo(gis("618.74", "48.67"));
        assertThat(spouseAllowanceIn(response, "2026-02")).isEqualTo(allowance("1361.05", "48.67"));
        assertThat(spouseAllowanceIn(response, "2026-03")).isEqualTo(AllowanceAmounts.NONE);
        assertThat(response.month(month("2026-03")).gis()).isEqualTo(gis("937.00", "0"));
        assertThat(response.month(month("2026-04")).gis()).isEqualTo(gis("937.94", "0"));
        assertThat(response.month(month("2026-07")).gis()).isEqualTo(gis("949.20", "173.97"));
        assertThat(response.month(month("2026-11")).gis()).isEqualTo(gis("962.49", "176.41"));
        assertThat(response.monthly()).isEqualTo(gis("962.49", "176.41"));
        assertThat(response.annual()).isEqualTo(gis("10723.37", "1148.48"));
        assertThat(response.findSpouseAllowance().orElseThrow().monthly()).isEqualTo(AllowanceAmounts.NONE);
        assertThat(response.findSpouseAllowance().orElseThrow().annual()).isEqualTo(allowance("2722.10", "97.34"));
        assertThat(response.findProvincialSupplement().orElseThrow().monthly()).isEqualTo(money("92"));
        assertThat(gains(response)).isEqualTo(money("1092"));
    }

    // The Allowance for the Survivor (s. 21, 22(4), 22.1(3))

    /** January 2026, nil income, Sam a survivor of the late spouse given. */
    private static GisResponse survivor(
            PersonalInformation.PersonalInformationBuilder sam, GisRequest.DeceasedSpouse.DeceasedSpouseBuilder late) {
        return calculateGis(GisRequest.builder()
                .month(month("2026-01"))
                .income(Money.ZERO)
                .personalInformation(sam.build())
                .deceasedSpouse(late.build())
                .build());
    }

    private static GisRequest.DeceasedSpouse.DeceasedSpouseBuilder diedOn(String date) {
        return GisRequest.DeceasedSpouse.builder().dateOfDeath(day(date));
    }

    private static AllowanceAmounts survivorAllowanceForTheYear(GisResponse response) {
        return response.findSurvivorAllowance().orElseThrow().annual();
    }

    /**
     * Sam, born 1963-03-20, widowed on 2025-08-31, ten years' residence, nil income: a survivor 60 to 64 every month
     * (s. 21(1)(a)), at the Allowance for the Survivor's maximum, the pension equivalent plus the survivor's supplement
     * equivalent and the single top-up: January to March $742.31 + $766.42 = $1,508.73 and $171.74, April to June
     * $743.05 + $767.19 = $1,510.24 and $171.91, July to September $1,528.37 and $173.97, October to December $762.50 +
     * $787.27 = $1,549.77 and $176.41. The year: 3 × ($1,508.73 + $1,510.24 + $1,528.37 + $1,549.77) = $18,291.33 and 3
     * × ($171.74 + $171.91 + $173.97 + $176.41) = $2,082.09.
     */
    @Test
    void aSurvivorIsPaidTheAllowanceForTheSurvivor() {
        var response = survivor(sam("1963-03-20"), diedOn("2025-08-31"));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE_FOR_THE_SURVIVOR, 1, 12));
        assertThat(response.findSurvivorAllowance().orElseThrow().monthly()).isEqualTo(allowance("1508.73", "171.74"));
        assertThat(survivorAllowanceIn(response, "2026-04")).isEqualTo(allowance("1510.24", "171.91"));
        assertThat(survivorAllowanceIn(response, "2026-07")).isEqualTo(allowance("1528.37", "173.97"));
        assertThat(survivorAllowanceIn(response, "2026-10")).isEqualTo(allowance("1549.77", "176.41"));
        assertThat(survivorAllowanceForTheYear(response)).isEqualTo(allowance("18291.33", "2082.09"));
        assertThat(response.annual()).isEqualTo(GisAmounts.NONE);
    }

    /**
     * Sam, born 1962-01-01, 15 years' residence (ten from 2021-09-20), ceases to reside on 2026-09-20; widowed on
     * 2026-09-01. No approval given: effective the day Sam became entitled (Regulations s. 12(3)(b)), the death,
     * September 1, resident the day before (s. 21(1)(b)). Paid from October (s. 21(6), 23(1)); s. 21(9)(b) bars nothing
     * until April 2027. October to December $1,549.77 and $176.41; the year $4,649.31 and $529.23.
     */
    @Test
    void aSurvivorsApplicationLeftOutIsApprovedOnTheDeath() {
        var response = survivor(
                sam("1962-01-01").residencyYears(15).periodsAbroad(List.of(ceasedToReside("2026-09-20"))),
                diedOn("2026-09-01"));

        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE_FOR_THE_SURVIVOR, 10, 12));
        assertThat(survivorAllowanceIn(response, "2026-10")).isEqualTo(allowance("1549.77", "176.41"));
        assertThat(survivorAllowanceForTheYear(response)).isEqualTo(allowance("4649.31", "529.23"));
    }

    /**
     * Sam, born 1963-01-10, 15 years' residence, ceased to reside on 2025-11-10; the spouse, a pensioner, died on
     * 2025-12-20. The couple's joint Allowance application was approved in May 2024, while Sam was resident, and covers
     * the payment periods of the death and the next, so no application is required of the survivor (s. 21(5)): the
     * Allowance for the Survivor from January 2026 (s. 21(6)). An own application approved after the death would pay
     * nothing (abroad the day before). s. 21(9)(b): December to May the six months outside Canada, none from June.
     * January to March $1,508.73 and $171.74, April and May $1,510.24 and $171.91; the year $7,546.67 and $859.04.
     */
    @Test
    void aJointApplicationStandsForTheSurvivor() {
        var response = survivor(
                sam("1963-01-10")
                        .residencyYears(15)
                        .allowanceApproved(month("2024-05"))
                        .periodsAbroad(List.of(ceasedToReside("2025-11-10"))),
                diedOn("2025-12-20"));

        assertJanuaryToMayOfTheSurvivorsAllowance(response);
    }

    /**
     * The same with no approval given, the late spouse a pensioner since March 2020: the applications are taken as made
     * as soon as Sam was entitled, on the 60th birthday, 2023-01-10, as the spouse of a pensioner (s. 19(1)); the
     * couple's joint application, approved effective that day (Regulations s. 12(2)), Sam resident the day before, stands
     * for the survivor (s. 21(5)). The same months and figures.
     */
    @Test
    void aJointApplicationTakenAsMadeWhenEntitledStandsForTheSurvivor() {
        var response = survivor(
                sam("1963-01-10").residencyYears(15).periodsAbroad(List.of(ceasedToReside("2025-11-10"))),
                diedOn("2025-12-20").oasPensionFrom(month("2020-03")));

        assertJanuaryToMayOfTheSurvivorsAllowance(response);
    }

    /**
     * Sam, born 1963-03-20, widowed on 2025-08-31, marries again on 2026-05-01. s. 21(8): the Allowance for the
     * Survivor ceases on the expiration of the month Sam ceases to be a survivor, so May is paid and June on isn't. The
     * same months and figures.
     */
    @Test
    void theAllowanceForTheSurvivorEndsWithTheMonthOfRemarriage() {
        var response = survivor(sam("1963-03-20").marriedSinceDeath(day("2026-05-01")), diedOn("2025-08-31"));

        assertJanuaryToMayOfTheSurvivorsAllowance(response);
    }

    private void assertJanuaryToMayOfTheSurvivorsAllowance(GisResponse response) {
        assertThat(benefits(response)).isEqualTo(paid(Benefit.ALLOWANCE_FOR_THE_SURVIVOR, 1, 5));
        assertThat(survivorAllowanceIn(response, "2026-01")).isEqualTo(allowance("1508.73", "171.74"));
        assertThat(survivorAllowanceIn(response, "2026-05")).isEqualTo(allowance("1510.24", "171.91"));
        assertThat(survivorAllowanceForTheYear(response)).isEqualTo(allowance("7546.67", "859.04"));
    }

    // A quarter after the published ones (s. 12(2), 12.1(3); OAS Regulations s. 8)

    /**
     * A single pensioner with no income asks August 2027, prices rising 2% a year. Each quarter after January 2027's is
     * the quarter before's amount × the quarter's ratio to three decimals, to the cent: the three months' average index
     * ending two months before the quarter over the three before them (or the last higher quarter under s. 7(4)), each
     * average to one decimal. The index after November 2026's stored 169.3 grows with prices, to one decimal: December
     * 169.6, then 169.9, 170.1, 170.4, 170.7, 171.0, 171.3, 171.5 in July 2027.
     *
     * <p>January (published): $966.34 and $177.12 (average 170.1). April: (169.3, 169.6, 169.9) 169.6 < 170.1, no
     * decrease (s. 7(4)), so $966.34 and $177.12. July: 170.4 over 170.1, 1.002: $968.27 and $177.47, August's.
     * October: 171.3 over 170.4, 1.005: $973.11 and $178.36. The year, three months of each: $11,622.18 and $2,130.21.
     */
    @Test
    void aQuarterAfterThePublishedOnesIsTheOneBeforeTimesItsRatioToThreeDecimals() {
        var response = calculateGis(GisRequest.builder()
                .month(month("2027-08"))
                .inflationRate(Rate.of("0.02"))
                .income(Money.ZERO)
                .build());

        assertThat(response.month(month("2027-01")).gis()).isEqualTo(gis("966.34", "177.12"));
        assertThat(response.month(month("2027-04")).gis()).isEqualTo(gis("966.34", "177.12"));
        assertThat(response.monthly()).isEqualTo(gis("968.27", "177.47"));
        assertThat(response.month(month("2027-10")).gis()).isEqualTo(gis("973.11", "178.36"));
        assertThat(response.annual()).isEqualTo(gis("11622.18", "2130.21"));
    }

    /**
     * OAS Regs. s. 6: when a spouse's Allowance is positive but at or below $2.00/month (after rounding base and
     * top-up to cents), it is raised to exactly $2.00/month (never overshooting to $2.01).
     */
    @Test
    void spouseAllowanceBelowMinimumRaisesToExactlyTwoDollars() {
        // Near the couple Allowance cutoff in Jan 2026: test incomes where Allowance is positive and <= $2.00.
        for (int dollars = 40_000; dollars <= 42_000; dollars += 4) {
            var response = calculateGis(GisRequest.builder()
                    .month(month("2026-01"))
                    .spouse(GisRequest.Spouse.RECEIVES_ALLOWANCE)
                    .income(Money.of(dollars))
                    .spouseIncome(Money.ZERO)
                    .build());
            var allowance = response.month(month("2026-01")).allowance();
            if (allowance != null) {
                Money total = allowance.base().plus(allowance.topUp());
                if (total.isPositive()) {
                    assertThat(total).isGreaterThanOrEqualTo(money("2.00"));
                    if (!total.isGreaterThan(money("2.50"))) {
                        assertThat(total).isEqualTo(money("2.00"));
                    }
                }
            }
        }
    }
}
