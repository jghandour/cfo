package com.jagsits.financial.hst;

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

import com.jagsits.financial.hst.HstComparison.Period;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The HST calculator's input tax credits at whole cases worked by hand from the law before the engine ran: the
 * simplified method, its base, its limits and its end in the year (Streamlined Accounting (GST/HST) Regulations ss.
 * 21.1 to 21.4), and the credits every method claims on meals (ETA s. 236(1)) and passenger vehicles (s. 201), with
 * the other methods' lines and the reporting for the same year. Each asserts the figures its working gives.
 */
class HstSimplifiedWorkedExamplesTest implements WithAssertions {

    // The credits every method claims

    /**
     * $100,000 of sales, $10,000 of taxable expenses, $2,000 of meals and entertainment and $1,000 of long-haul truck
     * drivers' meals. Regular: $13,000 collected; credits $1,300 + $260 + $130 = $1,690; added back (ETA s. 236(1)) 50%
     * of $260 and 20% of $130, $156: net $11,466. Simplified: every personal property and service is in its base (s.
     * 21.3(2)), the meals too: $13,000, with HST $14,690, × 13/113 = $1,690; the same $156 added back; $11,466. Written
     * for a defect: the meals were claimed apart, the base $11,300. Quick: $113,000 at 8.8%, $9,944, less $300: $9,644;
     * no credits on running costs, so nothing added back.
     */
    @Test
    void mealsAreInTheSimplifiedMethodsBaseAndHalfTheirCreditsAddedBack() {
        var comparison = compare(HstRequest.builder()
                .sales(money("100000"))
                .taxableExpenses(money("10000"))
                .mealsAndEntertainment(money("2000"))
                .longHaulTruckDriverMeals(money("1000")));

        assertThat(regularLines(comparison)).containsExactly(amounts("13000", "1690", "11466"));
        assertThat(comparison.regular().adjustmentsAdded()).isEqualTo(money("156"));
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("14690", "1690", "11466"));
        assertThat(comparison.simplified().adjustmentsAdded()).isEqualTo(money("156"));
        assertThat(comparison.quick().salesAndOtherRevenue()).isEqualTo(money("113000"));
        assertThat(comparison.quick().remittedOnRevenue()).isEqualTo(money("9944"));
        assertThat(comparison.quick().adjustmentsAdded()).isEqualTo(money("0"));
        assertThat(comparison.quick().netTax()).isEqualTo(money("9644"));
    }

    /**
     * $200,000 of sales, $10,000 of taxable expenses; passenger vehicles costing $50,000 (acquired 2023) and $30,000
     * (2025), and a zero-emission one costing $70,000 (2022). Their limits (Income Tax Regulations s. 7307(1)(b),
     * (1.1)): $36,000 for 2023, $38,000 for 2025, which $30,000 is under, $59,000 for the zero-emission one of 2022:
     * credits on $125,000 (ETA s. 201), $16,250. Regular: $26,000 less $1,300 and $16,250, $17,550: $8,450. Quick:
     * $226,000 × 8.8% = $19,888 less $300 less the vehicles' $16,250: $3,338; kept $6,412; it saves $5,112.
     * Simplified: purchases with HST $160,000 × 1.13 = $180,800, × 13/113 = $20,800, less s. 21.3(4)'s excess over the
     * limits, 13/113 × $25,000 × 1.13 = $3,250: $17,550, $8,450. Reporting: the quick method's $3,338 is $3,000 or
     * more (s. 237(3)): instalments of $834.50.
     */
    @Test
    void passengerVehiclesCreditsAreOnTheLimitsOfTheirYears() {
        var comparison = compare(HstRequest.builder()
                .sales(money("200000"))
                .taxableExpenses(money("10000"))
                .passengerVehicles(List.of(vehicle("50000", 2023), vehicle("30000", 2025)))
                .zeroEmissionPassengerVehicles(List.of(vehicle("70000", 2022))));

        assertThat(regularLines(comparison)).containsExactly(amounts("26000", "17550", "8450"));
        assertThat(quickLines(comparison)).containsExactly(amounts("226000", "19888", "300", "3338", "6412"));
        assertThat(comparison.quick().inputTaxCredits()).isEqualTo(money("16250"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("5112"));
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("180800", "17550", "8450"));
        assertThat(comparison.reporting().annual().instalmentsRequired()).isTrue();
        assertThat(instalments(comparison)).containsExactly(amounts("834.50", "834.50", "834.50", "834.50"));
    }

    private static HstRequest.PassengerVehicle vehicle(String cost, int year) {
        return HstRequest.PassengerVehicle.builder()
                .cost(money(cost))
                .year(Year.of(year))
                .build();
    }

    /**
     * $200,000 of sales, $20,000 of taxable expenses, $10,000 of equipment, $100,000 of real property (a building) and
     * $2,000 of meals. The simplified method's base is personal property and services (s. 21.3(2)): $32,000, with HST
     * $36,160, × 13/113 = $4,160; the building is outside it, its credits 13%, $13,000: $17,160. The meals' credits,
     * $260, half added back, $130: net $26,000 + $130 − $17,160 = $8,970, the regular method's too. Quick: $226,000 ×
     * 8.8% = $19,888 less $300 less the capital property's $14,300: $5,288; kept $6,412; it saves $3,682. Reporting:
     * $200,000, quarterly; instalments of $1,322.
     */
    @Test
    void theSimplifiedMethodsBaseIsPersonalPropertyAndServices() {
        var comparison = compare(HstRequest.builder()
                .sales(money("200000"))
                .taxableExpenses(money("20000"))
                .capitalPurchases(money("10000"))
                .realPropertyPurchases(money("100000"))
                .mealsAndEntertainment(money("2000")));

        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(comparison.simplified().ending()).isNull();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("36160", "17160", "8970"));
        assertThat(comparison.simplified().adjustmentsAdded()).isEqualTo(money("130"));
        assertThat(regularLines(comparison)).containsExactly(amounts("26000", "17160", "8970"));
        assertThat(comparison.regular().adjustmentsAdded()).isEqualTo(money("130"));
        assertThat(quickLines(comparison)).containsExactly(amounts("226000", "19888", "300", "5288", "6412"));
        assertThat(comparison.quick().inputTaxCredits()).isEqualTo(money("14300"));
        assertThat(comparison.quickMethodSaving().amount()).isEqualTo(money("3682"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("200000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(instalments(comparison)).containsExactly(amounts("1322", "1322", "1322", "1322"));
    }

    // The limits (s. 21.1, 21.2(1))

    /**
     * $400,000 of sales, $20,000 of taxable expenses; last year $800,000 of supplies before HST ($904,000 with it, its
     * revenue in the last four quarters), an associate's $200,000. The simplified method's threshold amount is the
     * consideration, without the tax (s. 21.1(1)): $800,000 + $200,000 = $1,000,000, not over: eligible. Written for a
     * defect: the test took the revenue with HST, $1,104,000, and refused it. Credits 13/113 × $22,600 = $2,600: net
     * $49,400, the regular method's too. Quick: its total threshold amount takes the tax (s. 2(3)), $1,130,000, over
     * $400,000; as computed, $39,776 less $300: $39,476; kept $12,524. Reporting: $1,000,000; the regular method's
     * $49,400, instalments of $12,350.
     */
    @Test
    void theSuppliesTestIsOnTheSuppliesBeforeTax() {
        var comparison = compare(HstRequest.builder()
                .sales(money("400000"))
                .taxableExpenses(money("20000"))
                .priorSupplies(money("800000"))
                .priorRevenue(money("904000"))
                .associatedSupplies(money("200000")));

        assertThat(comparison.simplified().eligible()).isTrue();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("22600", "2600", "49400"));
        assertThat(regularLines(comparison)).containsExactly(amounts("52000", "2600", "49400"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("452000", "39776", "300", "39476", "12524"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("1000000"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("49400"));
        assertThat(instalments(comparison)).containsExactly(amounts("12350", "12350", "12350", "12350"));
    }

    /**
     * $900,000 of sales, $600,000 of taxable expenses and a $3,000,000 building, nothing of last year's purchases given.
     * The purchase threshold takes each purchase's cost and its tax (s. 21.1(3)): $3,600,000 × 1.13 = $4,068,000, over
     * $4,000,000: not available (s. 21.2(1)(c)). Written for a defect: the test took them before HST and allowed it. As
     * computed: 13/113 × $678,000 = $78,000 and the building's $390,000, $468,000: net −$351,000, the regular method's
     * too. Quick: $1,017,000, over $400,000; as computed, $89,496 less $300 less the building's $390,000: −$300,804;
     * kept $27,804. Reporting: the regular method's −$351,000, under $3,000: no instalments.
     */
    @Test
    void thePurchaseThresholdTakesThePurchasesWithTheirTax() {
        var comparison = compare(withABuilding());

        assertThat(comparison.simplified().eligible()).isFalse();
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("678000", "468000", "-351000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("117000", "468000", "-351000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("1017000", "89496", "300", "-300804", "27804"));
        assertThat(comparison.quick().inputTaxCredits()).isEqualTo(money("390000"));
        assertThat(comparison.reporting().netTax()).isEqualTo(money("-351000"));
        assertThat(comparison.reporting().annual().instalmentsRequired()).isFalse();
        assertThat(instalments(comparison)).isEmpty();
    }

    /**
     * The same, last year's purchases given, $4,000,000 with their tax: the purchase threshold for the year (s. 21.1(3))
     * doesn't exceed $4,000,000, so it is available. This year's purchases to date (s. 21.1(4)), $4,068,000 spread
     * evenly, pass $4,000,000 on day 359 ($4,068,000 × d / 365 > $4,000,000 for d > 358.9): the method ends at the end
     * of day 358 (s. 21.2(2)(c)). Under it 358/365 of the expenses, with HST $664,997.26, × 13/113 = $76,504.11; the
     * other $11,506.85 at 13% (s. 21.4(2)), $1,495.89; with the building's $390,000, $468,000: −$351,000. The other
     * methods as without it. Filing annually, the quarters' $225,000 and $450,000 keep it annual all year.
     */
    @Test
    void thePurchasesToDateEndTheMethodTheDayBeforeTheyPassTheThreshold() {
        var comparison = compare(withABuilding().priorPurchases(money("4000000")));

        var simplified = comparison.simplified();
        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(
                        HstComparison.PurchaseThreshold.builder().lastDay(358).build());
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("664997.26", "468000", "-351000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("117000", "468000", "-351000"));
        assertThat(quickLines(comparison)).containsExactly(amounts("1017000", "89496", "300", "-300804", "27804"));
        assertThat(comparison.reporting().annual().lastQuarter()).isNull();
        assertThat(instalments(comparison)).isEmpty();
    }

    /** $900,000 of sales, $600,000 of taxable expenses and a $3,000,000 building, all before HST. */
    private static HstRequest.HstRequestBuilder withABuilding() {
        return HstRequest.builder()
                .sales(money("900000"))
                .taxableExpenses(money("600000"))
                .realPropertyPurchases(money("3000000"));
    }

    // Its end in the year (s. 21.2(2))

    /**
     * $500,000 of sales, $125,000 a quarter; $600,000 of taxable expenses and $3,000,000 of capital purchases, $3,000,000
     * of them in the first quarter and $200,000 in each other; last year $500,000 of supplies and $1,000,000 of
     * purchases with HST: eligible. The purchases to date with HST (s. 21.1(4)): $3,390,000, $3,616,000, $3,842,000,
     * $4,068,000, the fourth quarter passing $4,000,000. Each quarter spread through its 365/4 days, the limit is reached
     * 365 × (3 × $226,000 + $158,000) / (4 × $226,000) = 337.54 days in: the method ends with day 337 (s. 21.2(2)(c)).
     * Under it the first three quarters' $3,400,000 and 253/365 of the fourth's $200,000, unrounded, with HST
     * $3,998,652.05; credits 13/113 of it and 13% of the rest, $468,000: −$403,000, the regular method's too. The
     * returns: $16,250 collected each, credits $390,000 in the first and $26,000 in each other: −$373,750, then −$9,750
     * three times. Quick: $565,000, over $400,000; as computed, $49,720 less $300 less the capital purchases' credits,
     * each return's to the cent, $325,000 and $21,666.67 three times, $390,000.01: −$340,580.01; kept $15,580.
     * Reporting: last year's $500,000, quarterly; under $3,000: no instalments.
     */
    @Test
    void thePurchasesToDateByQuarterEndTheMethodOnTheirDay() {
        var comparison = compare(HstRequest.builder()
                .sales(money("500000"))
                .taxableExpenses(money("600000"))
                .capitalPurchases(money("3000000"))
                .priorSupplies(money("500000"))
                .priorPurchases(money("1000000"))
                .months(quarters(
                        NO_SALES,
                        month("125000")
                                .taxableExpenses(money("500000"))
                                .capitalPurchases(money("2500000"))
                                .build(),
                        month("125000")
                                .taxableExpenses(money("33333.33"))
                                .capitalPurchases(money("166666.66"))
                                .build(),
                        month("125000")
                                .taxableExpenses(money("33333.33"))
                                .capitalPurchases(money("166666.66"))
                                .build(),
                        month("125000")
                                .taxableExpenses(money("33333.34"))
                                .capitalPurchases(money("166666.68"))
                                .build())));

        var simplified = comparison.simplified();
        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(
                        HstComparison.PurchaseThreshold.builder().lastDay(337).build());
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("3998652.05", "468000", "-403000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("65000", "468000", "-403000"));
        assertThat(returns(comparison))
                .containsExactly(
                        returned(Period.QUARTERLY, 3, "-373750"),
                        returned(Period.QUARTERLY, 6, "-9750"),
                        returned(Period.QUARTERLY, 9, "-9750"),
                        returned(Period.QUARTERLY, 12, "-9750"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().inputTaxCredits()).isEqualTo(money("390000.01"));
        assertThat(quickLines(comparison)).containsExactly(amounts("565000", "49720", "300", "-340580.01", "15580"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("500000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(instalments(comparison)).isEmpty();
    }

    /**
     * Using the simplified method at the year's start; last year $1,200,000 of supplies; this year $1,200,000 of sales
     * and $100,000 of taxable expenses spread evenly. An election in effect ends only as s. 21.2(2) says: (b), the
     * year's threshold amount, $1,200,000, is over $1,000,000, so it ends with the first quarter. (c) tests this year's
     * purchases to date, $113,000, never over; (a)'s quarters, $300,000 and $600,000, aren't over. Under it the first
     * quarter's $25,000, with HST $28,250, × 13/113 = $3,250; the rest at 13% (s. 21.4(2)), $9,750: $13,000, net
     * $143,000, the regular method's too. Quick: $1,356,000, over $400,000; as computed, $119,328 less $300: $119,028;
     * kept $36,972. Reporting: $1,200,000, quarterly; filing annually, the quarters' $300,000 and $600,000 keep it
     * annual all year: instalments of $35,750.
     */
    @Test
    void anElectionInEffectEndsWithTheFirstQuarterOfAYearOverTheLimit() {
        var comparison = compare(HstRequest.builder()
                .sales(money("1200000"))
                .taxableExpenses(money("100000"))
                .priorSupplies(money("1200000"))
                .simplifiedMethodElected(true));

        var simplified = comparison.simplified();
        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(HstComparison.YearThreshold.builder().build());
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("28250", "13000", "143000"));
        assertThat(regularLines(comparison)).containsExactly(amounts("156000", "13000", "143000"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(quickLines(comparison)).containsExactly(amounts("1356000", "119328", "300", "119028", "36972"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("1200000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(comparison.reporting().annual().lastQuarter()).isNull();
        assertThat(instalments(comparison)).containsExactly(amounts("35750", "35750", "35750", "35750"));
    }

    /**
     * $600,000 of taxed sales and $1,500,000 of zero-rated exports spread evenly, $50,000 of taxable expenses; last year
     * $900,000 of supplies. The simplified method's threshold amounts take every taxable supply wherever made, exports
     * in (s. 21.1(1), (2)): eligible on last year's $900,000; the third quarter's $1,050,000 is over $1,000,000, so it
     * ends with the third (s. 21.2(2)(a); without the exports it would last the year). Under it 3/4 × $56,500 =
     * $42,375, × 13/113 = $4,875; the last quarter's $12,500 at 13%, $1,625: $6,500, net $71,500, the regular
     * method's too. Quick: with the exports $2,178,000 (s. 2(3)(a)), over $400,000; as computed, the taxed sales' 8.8%
     * × $678,000 = $59,664 less $300: $59,364; kept $18,636. Reporting: last year's $900,000, quarterly; filing
     * annually, the quarters count the supplies made in Canada without exports (ETA s. 249(2)), $150,000 and $300,000:
     * annual all year; instalments of $17,875.
     */
    @Test
    void anExportersSimplifiedMethodEndsOnItsExports() {
        var comparison = compare(HstRequest.builder()
                .sales(money("600000"))
                .exports(money("1500000"))
                .taxableExpenses(money("50000"))
                .priorSupplies(money("900000")));

        var simplified = comparison.simplified();
        assertThat(simplified.eligible()).isTrue();
        assertThat(simplified.ending())
                .isEqualTo(
                        HstComparison.QuarterThreshold.builder().lastQuarter(3).build());
        assertThat(simplifiedLines(comparison)).containsExactly(amounts("42375", "6500", "71500"));
        assertThat(regularLines(comparison)).containsExactly(amounts("78000", "6500", "71500"));
        assertThat(comparison.quick().eligible()).isFalse();
        assertThat(comparison.quick().fiscalYearRevenue()).isEqualTo(money("2178000"));
        assertThat(quickLines(comparison)).containsExactly(amounts("678000", "59664", "300", "59364", "18636"));
        assertThat(comparison.reporting().thresholdAmount()).isEqualTo(money("900000"));
        assertThat(comparison.reporting().period()).isEqualTo(Period.QUARTERLY);
        assertThat(comparison.reporting().annual().lastQuarter()).isNull();
        assertThat(instalments(comparison)).containsExactly(amounts("17875", "17875", "17875", "17875"));
    }
}
