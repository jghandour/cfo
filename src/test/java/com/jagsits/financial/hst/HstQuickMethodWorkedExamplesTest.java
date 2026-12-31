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
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.hst.HstComparison.Period;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The HST calculator's quick method at whole cases worked by hand from the law before the engine ran: its limit on the
 * total threshold amount with the associates' (Streamlined Accounting (GST/HST) Regulations ss. 2(3), 16), its goods
 * rate (s. 15(5)), the supplies it remits on and those whose tax it remits in full (ss. 15(1), 17(1)), with the other
 * methods' lines and the reporting for the same year. Each asserts the figures its working gives.
 */
class HstQuickMethodWorkedExamplesTest implements WithAssertions {

    // The goods rate (s. 15(5)(a): the cost at least 40% of the basic threshold amount)

    /**
     * A business selling goods: $300,000 of sales this year, $339,000 with 13%; $200,000 of revenue with HST in the last
     * four quarters, all made in Canada, its basic threshold supplies, and $100,000 of goods bought for resale then;
     * $10,000 of taxable expenses. $100,000 is at least 40% of $200,000, $80,000: the goods rate, 4.4%. Written for a
     * defect: it was tested against this year's $339,000 (40%: $135,600) and fell to the services rate. Quick: 4.4% ×
     * $339,000 = $14,916 less the 1% credit on $30,000, $300: $14,616; kept $39,000 − $14,916 + $300 = $24,384. Regular:
     * $39,000 less $1,300, $37,700; the quick method saves $23,084. Simplified: 13/113 × $11,300 = $1,300, $37,700.
     * Reporting: $300,000, quarterly, annual or monthly by election; filing annually, instalments of $14,616 ÷ 4 =
     * $3,654.
     */
    @Test
    void theGoodsRateIsTestedOnTheThresholdPeriodsOwnFigures() {
        var comparison = compare(HstRequest.builder()
                .sales(money("300000"))
                .businessType(HstRequest.BusinessType.GOODS_FOR_RESALE)
                .taxableExpenses(money("10000"))
                .priorRevenue(money("200000"))
                .costOfPropertyForSale(money("100000"))
                .basicThresholdSupplies(money("200000")));

        assertThat(comparison.quick().remittanceRate()).isEqualTo(Rate.of("0.044"));
        assertThat(quickLines(comparison)).containsExactly(amounts("339000", "14916", "300", "14616", "24384"));
        assertThat(regularLines(comparison)).containsExactly(amounts("39000", "1300", "37700"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("23084"));
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "37700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("300000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(comparison.reporting().annual().returnDueMonthsAfterPeriod()).isEqualTo(3);
        assertThat(instalments(comparison)).containsExactly(amounts("3654", "3654", "3654", "3654"));
    }

    /**
     * A grocer: $100,000 of taxable sales and $250,000 of basic groceries (zero-rated, Part III of Schedule VI), $10,000
     * of taxable expenses, $50,000 of goods but groceries bought for resale, its basic threshold supplies $113,000. The
     * total threshold amount, this year's standing in, takes the groceries (s. 2(3)(a)): $100,000 + $13,000 + $250,000 =
     * $363,000, within $400,000. The goods rate's basic threshold amount leaves them out (s. 15(5)(a)): 40% × $113,000 =
     * $45,200, and $50,000 is more: 4.4%. A zero-rated supply isn't a specified supply (s. 15(1)(b)): line 101 is
     * $113,000, × 4.4% = $4,972, less $300: $4,672; kept $13,000 − $4,972 + $300 = $8,328. Regular: $13,000 less
     * $1,300, $11,700; the quick method saves $7,028. Simplified: this year's supplies wherever made, $350,000, within
     * $1,000,000 (s. 21.1(1)(a)): $11,300 × 13/113 = $1,300, $11,700. Reporting: the supplies made in Canada, $350,000
     * (ETA s. 249(1)); filing annually, instalments of $1,168.
     */
    @Test
    void basicGroceriesCountInTheThresholdsButNotTheRemittance() {
        var comparison = compare(HstRequest.builder()
                .sales(money("100000"))
                .basicGrocerySales(money("250000"))
                .businessType(HstRequest.BusinessType.GOODS_FOR_RESALE)
                .taxableExpenses(money("10000"))
                .costOfPropertyForSale(money("50000"))
                .basicThresholdSupplies(money("113000")));

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(comparison.quick().fiscalYearRevenue()).isEqualTo(money("363000"));
        assertThat(comparison.quick().remittanceRate()).isEqualTo(Rate.of("0.044"));
        assertThat(quickLines(comparison)).containsExactly(amounts("113000", "4972", "300", "4672", "8328"));
        assertThat(regularLines(comparison)).containsExactly(amounts("13000", "1300", "11700"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("7028"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "11700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("350000"));
        assertThat(instalments(comparison)).containsExactly(amounts("1168", "1168", "1168", "1168"));
    }

    // The limit (s. 16(1)(b), (2)(b); s. 2(3))

    /**
     * On the quick method since before the year, filing annually; last year's revenue with HST $390,000, within
     * $400,000 (s. 15(3)(b)), so it applies all year: $400,000 of sales, $452,000 × 8.8% = $39,776, less $300: $39,476;
     * kept $12,524. Next year carries the annual period (this year's $400,000 at most $1,500,000, ETA s. 245(2)(a)(ii)),
     * a fiscal year whose total threshold amount, this year's $452,000, is over $400,000: s. 16(2)(b) ends the election
     * with this year. Regular: $52,000; the quick method saves $12,524, the year's net tax $39,476. Reporting: annual,
     * carried, its return three months after the year; quarterly or monthly by election; instalments of $9,869.
     * Simplified: allowed, no purchases, $52,000.
     */
    @Test
    void anAnnualFilersElectionEndsWithTheYearThatPassesTheLimit() {
        var comparison = compare(HstRequest.builder()
                .sales(money("400000"))
                .priorRevenue(money("390000"))
                .priorPeriod(Period.ANNUAL)
                .quickElectionDay(day("2025-01-01")));

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison)).containsExactly(amounts("452000", "39776", "300", "39476", "12524"));
        assertThat(comparison.quick().fiscalYearRevenue()).isEqualTo(money("452000"));
        assertThat(comparison.quick().inEffectNextYear()).isFalse();
        assertThat(regularLines(comparison)).containsExactly(amounts("52000", "0", "52000"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("12524"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("39476"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.ANNUAL);
        assertThat(comparison.reporting().electablePeriods())
                .containsExactlyInAnyOrder(Period.QUARTERLY, Period.MONTHLY);
        assertThat(comparison.reporting().returnDueMonthsAfterPeriod()).isEqualTo(3);
        assertThat(instalments(comparison)).containsExactly(amounts("9869", "9869", "9869", "9869"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().netTax()).isEqualTo(money("52000"));
    }

    /**
     * $300,000 of sales, $339,000 of revenue with HST in the last four quarters, $10,000 of taxable expenses; an
     * associate with $54,000 of supplies and $7,000 of tax on them, given. The total threshold amount (s. 2(3)(a), (b)):
     * $339,000 + $54,000 + $7,000 = $400,000, not over: eligible. 8.8% × $339,000 = $29,832 less $300: $29,532; kept
     * $9,468. Regular: $37,700; the quick method saves $8,168. Simplified: $300,000 + $54,000 = $354,000, within
     * $1,000,000; 13/113 × $11,300 = $1,300, $37,700. Reporting: $354,000; instalments of $29,532 ÷ 4 = $7,383.
     */
    @Test
    void theAssociatesGivenTaxBringsTheLimitToTheCent() {
        var comparison =
                compare(withAnAssociate().associatedSupplies(money("54000")).associatedTax(money("7000")));

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison)).containsExactly(amounts("339000", "29832", "300", "29532", "9468"));
        assertThat(regularLines(comparison)).containsExactly(amounts("39000", "1300", "37700"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("8168"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "37700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("354000"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("29532"));
        assertThat(instalments(comparison)).containsExactly(amounts("7383", "7383", "7383", "7383"));
    }

    /**
     * The same, the associate's tax not given: the province's 13% on its $54,000, $7,020, so $339,000 + $54,000 + $7,020
     * = $400,020, over $400,000: not available. Written for a defect: the $54,000 was taken as including its tax,
     * $393,000, and allowed. As computed: $29,532, kept $9,468. Regular and simplified $37,700, the simplified eligible
     * on $354,000. Reporting: $354,000; the regular method's $37,700, instalments of $9,425.
     */
    @Test
    void theAssociatesTaxNotGivenIsTheProvincesRateOnItsSupplies() {
        var comparison = compare(withAnAssociate().associatedSupplies(money("54000")));

        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().netTax()).isEqualTo(money("29532"));
        assertThat(comparison.quick().kept()).isEqualTo(money("9468"));
        assertThat(comparison.regular().netTax()).isEqualTo(money("37700"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().netTax()).isEqualTo(money("37700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("354000"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("37700"));
        assertThat(instalments(comparison)).containsExactly(amounts("9425", "9425", "9425", "9425"));
    }

    /**
     * The same business; the associate's $100,000 of supplies last year, $60,000 of them the sale of equipment it held
     * as capital property, its tax not given. The quick method's limit leaves out its sales of capital assets (s.
     * 2(3)(b)): $40,000 with 13%, $45,200; $339,000 + $45,200 = $384,200, within $400,000: eligible (with the equipment,
     * $452,000). $29,532, kept $9,468; regular $37,700; it saves $8,168. The simplified method's leaves out only real
     * property that is capital property (s. 21.1(1)(b)): $300,000 + $100,000 = $400,000, the quarters' $100,000 and
     * $200,000, all within $1,000,000; $1,300 of credits, $37,700. Reporting, the equipment in (ETA s. 249(1)):
     * $400,000, quarterly; filing annually, the quarters' $100,000 and $200,000 within $1,500,000; instalments of
     * $7,383.
     */
    @Test
    void theAssociatesCapitalAssetsAreOutOfTheQuickMethodsLimitAlone() {
        var comparison = compare(
                withAnAssociate().associatedSupplies(money("100000")).associatedCapitalAssetSales(money("60000")));

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison)).containsExactly(amounts("339000", "29832", "300", "29532", "9468"));
        assertThat(comparison.regular().netTax()).isEqualTo(money("37700"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("8168"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending()).isNull();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "37700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("400000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(comparison.reporting().annual().lastQuarter()).isNull();
        assertThat(instalments(comparison)).containsExactly(amounts("7383", "7383", "7383", "7383"));
    }

    /**
     * $200,000 of sales and $10,000 of taxable expenses; an associate's $200,000 of supplies last year, $100,000 of
     * them land it holds as inventory. The quick method's limit leaves out every sale of real property (s. 2(3)(b)):
     * $100,000 and its $13,000, with this year's $226,000, $339,000: available (with the land, $452,000). 8.8% ×
     * $226,000 = $19,888, less $300: $19,588; kept $6,412; it saves $24,700 − $19,588 = $5,112. The simplified method's
     * leaves out only capital property (s. 21.1(1)(b)): $400,000, the quarters' $100,000 and $200,000; $1,300 of credits,
     * $24,700. Reporting (ETA s. 249(1)(b), as s. 21.1(1)(b)): $400,000, quarterly; instalments of $4,897. Regular:
     * $26,000 less $1,300, $24,700.
     */
    @Test
    void theAssociatesRealPropertyHeldForSaleIsOutOfTheQuickMethodsLimitAlone() {
        var comparison = compare(HstRequest.builder()
                .sales(money("200000"))
                .taxableExpenses(money("10000"))
                .associatedSupplies(money("200000"))
                .associatedRealPropertySales(money("100000")));

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison)).containsExactly(amounts("226000", "19888", "300", "19588", "6412"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("5112"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending()).isNull();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "24700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("400000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(instalments(comparison)).containsExactly(amounts("4897", "4897", "4897", "4897"));
        assertThat(regularLines(comparison)).containsExactly(amounts("26000", "1300", "24700"));
    }

    /**
     * $300,000 of taxed sales and $100,000 of zero-rated exports, $10,000 of taxable expenses, nothing of last year's
     * given. The quick method's limit takes supplies "made by the registrant" wherever made (s. 2(3)(a)): $339,000 +
     * $100,000 of exports, no tax on them, $439,000, over $400,000: not available. As computed: 8.8% × $339,000 =
     * $29,832, less $300: $29,532; kept $9,468. Regular: $39,000 less $1,300, $37,700. Simplified: this year's $400,000
     * with the exports stands in (s. 21.1(1)), within $1,000,000; the quarters' $100,000 and $200,000 don't end it;
     * 13/113 × $11,300 = $1,300, $37,700. Reporting: supplies made in Canada without exports (ETA s. 249(1)), the
     * $300,000; the regular method's $37,700: instalments of $9,425.
     */
    @Test
    void exportsCountInTheLimitButNotTheReportingThreshold() {
        var comparison = compare(HstRequest.builder()
                .sales(money("300000"))
                .exports(money("100000"))
                .taxableExpenses(money("10000")));

        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().fiscalYearRevenue()).isEqualTo(money("439000"));
        assertThat(quickLines(comparison)).containsExactly(amounts("339000", "29832", "300", "29532", "9468"));
        assertThat(regularLines(comparison)).containsExactly(amounts("39000", "1300", "37700"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending()).isNull();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("11300", "1300", "37700"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("300000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(comparison.reporting().netTax()).isEqualTo(money("37700"));
        assertThat(instalments(comparison)).containsExactly(amounts("9425", "9425", "9425", "9425"));
    }

    // The supplies that aren't specified supplies (s. 15(1)(a), (5.1); 17(1)'s B)

    /**
     * $380,000 of sales, $50,000 of them a building the business sold and $10,000 equipment, $20,000 of taxable
     * expenses. The limit leaves both out (s. 2(3)(a)): $320,000 + 13% = $361,600, available. Line 101 is the net
     * specified supplies, $361,600, × 8.8% = $31,820.80; their tax, 13% × $60,000 = $7,800, remitted in full (B): line
     * 103 $39,620.80; less $300 (D, on the specified supplies): $39,320.80; kept $49,400 − $39,620.80 + $300 =
     * $10,079.20. Regular: $49,400 less $2,600, $46,800; the quick method saves $7,479.20. Simplified: $380,000 within
     * $1,000,000, $22,600 of purchases with tax, the quarters' $95,000 and $190,000: $2,600 of credits, $46,800.
     * Reporting: $380,000, quarterly; instalments of a quarter of $39,320.80, $9,830.20.
     */
    @Test
    void itsOwnRealPropertyAndCapitalAssetsRemitTheirTaxInFull() {
        var comparison = compare(sellingABuilding());

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison))
                .containsExactly(amounts("361600", "31820.80", "300", "39320.80", "10079.20"));
        assertThat(comparison.quick().ineligibleSuppliesTax()).isEqualTo(money("7800"));
        assertThat(comparison.quick().collected()).isEqualTo(money("39620.80"));
        assertThat(regularLines(comparison)).containsExactly(amounts("49400", "2600", "46800"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("7479.20"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending()).isNull();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("22600", "2600", "46800"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("380000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(instalments(comparison)).containsExactly(amounts("9830.20", "9830.20", "9830.20", "9830.20"));
    }

    /**
     * The same, the building sold to a registrant, who self-assesses its tax (ETA s. 228(4)): the vendor collects none
     * (s. 221(2)(b)). Quick: the limit as before, $361,600; 8.8% of it $31,820.80, B now the equipment's $1,300 alone:
     * $33,120.80, less $300: $32,820.80; kept $42,900 − $33,120.80 + $300 = $10,079.20. Regular: 13% × $330,000 =
     * $42,900 less $2,600, $40,300; simplified the same. Reporting: $380,000 (the building isn't capital property),
     * quarterly; instalments of $8,205.20. The quick method saves $7,479.20.
     */
    @Test
    void realPropertySoldToARegistrantHasNoTaxCollected() {
        var comparison = compare(sellingABuilding().realPropertySalesToRegistrants(money("50000")));

        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison))
                .containsExactly(amounts("361600", "31820.80", "300", "32820.80", "10079.20"));
        assertThat(comparison.quick().ineligibleSuppliesTax()).isEqualTo(money("1300"));
        assertThat(comparison.quick().collected()).isEqualTo(money("33120.80"));
        assertThat(regularLines(comparison)).containsExactly(amounts("42900", "2600", "40300"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("22600", "2600", "40300"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("380000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(instalments(comparison)).containsExactly(amounts("8205.20", "8205.20", "8205.20", "8205.20"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("7479.20"));
    }

    /**
     * $300,000 of supplies last year, $300,000 of revenue with HST in the last four quarters; $1,000,000 of sales a
     * quarter, in the first a building held for sale, $400,000, in the second equipment, $100,000; no purchases.
     * Regular: $520,000. Quick: within the limit; line 101 the specified supplies, $3,500,000 + 13% = $3,955,000, ×
     * 8.8% = $348,040; the building's and the equipment's tax, $65,000, in full: line 103 $413,040; less $300:
     * $412,740, the net tax reporting takes; kept $107,260, what it saves. The quarters' returns: $678,000 × 8.8% =
     * $59,664 + $52,000 − $300 = $111,364; $1,017,000 × 8.8% = $89,496 + $13,000 = $102,496; $1,130,000 × 8.8% =
     * $99,440 twice. Simplified: eligible on last year's $300,000; the building, held for sale, counts in the quarters:
     * the third's $2,000,000 ends it with the third (s. 21.2(2)(a)); no purchases, $520,000. Reporting: last year's
     * $300,000, quarterly; filing annually the third quarter's $2,000,000 ends the annual period with the second (ETA s.
     * 248(2)(b), (3)). Its net tax by the quick method, both sales in it: $1,695,000 × 8.8% = $149,160 + $65,000 − $300
     * = $213,860. The instalment base the lesser of $213,860 × 4 / 2 = $427,720 and this year's $412,740: $103,185.
     */
    @Test
    void theQuarterlyReturnsRemitEachSalesTaxInItsQuarter() {
        var comparison = compare(HstRequest.builder()
                .sales(money("4000000"))
                .realPropertySales(money("400000"))
                .capitalAssetSales(money("100000"))
                .priorSupplies(money("300000"))
                .priorRevenue(money("300000"))
                .months(quarters(
                        NO_SALES,
                        month("1000000").realPropertySales(money("400000")).build(),
                        month("1000000").capitalAssetSales(money("100000")).build(),
                        month("1000000").build(),
                        month("1000000").build())));

        assertThat(regularLines(comparison)).containsExactly(amounts("520000", "0", "520000"));
        assertThat(comparison.quick().eligible()).isTrue();
        assertThat(quickLines(comparison)).containsExactly(amounts("3955000", "348040", "300", "412740", "107260"));
        assertThat(comparison.quick().ineligibleSuppliesTax()).isEqualTo(money("65000"));
        assertThat(comparison.quick().collected()).isEqualTo(money("413040"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("107260"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("412740"));
        assertThat(comparison.reporting().periods())
                .extracting(
                        p -> p.gst34().salesAndOtherRevenue(), p -> p.gst34().ineligibleSuppliesTax())
                .containsExactly(
                        tuple(money("678000"), money("52000")),
                        tuple(money("1017000"), money("13000")),
                        tuple(money("1130000"), Money.ZERO),
                        tuple(money("1130000"), Money.ZERO));
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.QUARTERLY, 3, "111364"),
                        returned(Period.QUARTERLY, 6, "102496"),
                        returned(Period.QUARTERLY, 9, "99440"),
                        returned(Period.QUARTERLY, 12, "99440"));
        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending())
                .isEqualTo(
                        HstComparison.QuarterThreshold.builder().lastQuarter(3).build());
        assertThat(comparison.simplified().netTax()).isEqualTo(money("520000"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("300000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        var annual = comparison.reporting().annual();
        assertThat(annual.lastQuarter()).isEqualTo(2);
        assertThat(annual.netTax()).isEqualTo(money("213860"));
        assertThat(instalments(comparison)).containsExactly(amounts("103185", "103185"));
    }

    // The election's end (s. 16(2))

    /**
     * On the quick method since before the year, last year's revenue with HST $500,000, its supplies in Canada
     * $1,000,000, filing annually; this year's sales $1,000,000, $600,000, $100,000 and $100,000 by quarter, no
     * purchases. Reporting: the annual period carries (ETA s. 245(2)(a)(ii)); the third quarter's threshold amount,
     * $1,600,000, ends it with the second (s. 248(2)(b), (3)), quarterly after. Quick: last year's $500,000 is over
     * $400,000 (s. 15(3)(b)); not a fiscal year that is a reporting period, so (b) doesn't end it; (c) ends it with the
     * first fiscal quarter that includes a reporting period, the third (the first period runs to the second's end):
     * the first three quarters by it, $1,700,000 × 1.13 = $1,921,000 × 8.8% = $169,048, less $300: $168,748; the fourth
     * by the regular method, $13,000; net $181,748; kept 13% × $1,700,000 = $221,000 − $169,048 + $300 = $52,252; not in
     * effect next year. The returns: the annual period's $1,808,000 × 8.8% = $159,104 less $300, $158,804; the third
     * quarter's $113,000 × 8.8% = $9,944; the fourth's $13,000 by the regular method. Regular: $234,000; the quick method
     * saves $52,252, the year's net tax $181,748. The short period's instalment base the lesser of $158,804 × 4 / 2 =
     * $317,608 and this year's $181,748: $45,437. Simplified: this year's $1,800,000 over $1,000,000, not available.
     */
    @Test
    void anElectionOverTheLimitEndsWithTheFirstQuarterThatIncludesAReportingPeriod() {
        var comparison = compare(HstRequest.builder()
                .sales(money("1800000"))
                .priorSuppliesInCanada(money("1000000"))
                .priorRevenue(money("500000"))
                .priorPeriod(Period.ANNUAL)
                .quickElectionDay(day("2025-01-01"))
                .months(quarters(
                        NO_SALES,
                        month("1000000").build(),
                        month("600000").build(),
                        month("100000").build(),
                        month("100000").build())));

        var quick = comparison.quick();
        assertThat(quick.eligible()).isTrue();
        assertThat(quick.lastQuarter()).isEqualTo(3);
        assertThat(quickLines(comparison)).containsExactly(amounts("1921000", "169048", "300", "181748", "52252"));
        assertThat(quick.regularPeriodsNetTax()).isEqualTo(money("13000"));
        assertThat(quick.inEffectNextYear()).isFalse();
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.ANNUAL, 6, "158804"),
                        returned(Period.QUARTERLY, 9, "9944"),
                        returned(Period.QUARTERLY, 12, "13000"));
        assertThat(comparison.reporting().periods())
                .extracting(p -> p.gst34().method())
                .containsExactly(HstComparison.Method.QUICK, HstComparison.Method.QUICK, HstComparison.Method.REGULAR);
        assertThat(comparison.regular().netTax()).isEqualTo(money("234000"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("52252"));
        var reporting = comparison.reporting();
        assertThat(reporting.period()).isEqualTo(Period.ANNUAL);
        assertThat(reporting.netTax()).isEqualTo(money("181748"));
        assertThat(reporting.monthlyFromQuarter()).isNull();
        assertThat(reporting.annual().lastQuarter()).isEqualTo(2);
        assertThat(reporting.annual().netTax()).isEqualTo(money("158804"));
        assertThat(instalments(comparison)).containsExactly(amounts("45437", "45437"));
        assertThat(comparison.simplified().eligible()).isFalse();
    }

    /** $380,000 of services sales, $50,000 of them a building and $10,000 equipment; $20,000 of taxable expenses. */
    private static HstRequest.HstRequestBuilder sellingABuilding() {
        return HstRequest.builder()
                .sales(money("380000"))
                .realPropertySales(money("50000"))
                .capitalAssetSales(money("10000"))
                .taxableExpenses(money("20000"));
    }

    /** $300,000 of services sales, $339,000 of revenue with HST in the last four quarters, $10,000 of expenses. */
    private static HstRequest.HstRequestBuilder withAnAssociate() {
        return HstRequest.builder()
                .sales(money("300000"))
                .taxableExpenses(money("10000"))
                .priorRevenue(money("339000"));
    }
}
