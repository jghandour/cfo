package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.Schedule1;
import com.jagsits.financial.common.specification.corporate.Schedule2;
import com.jagsits.financial.common.specification.corporate.Schedule4;
import com.jagsits.financial.common.specification.corporate.TaxableIncome;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Group (1)'s schedules, each case worked by hand from the Act and the forms before the model ran. */
class SpineHandWorkedTest implements WithAssertions {

    /**
     * Schedule 1 from the books: A = 200,000 + 6,000 - 1,000 + 4,000 + 2,500 + 20,000 - 30,000 = 201,500; added back
     * the tax provision, amortization, the gifts, half the gain (s. 38(a)) and half the meals (s. 67.1(1)) with a
     * fifth of the long-haul driver's (s. 67.1(1.1)): 58,000; taken off the book gain, the capital dividend (s. 83(2))
     * and the capital cost allowance: 34,500. Net income 225,000; the gifts are within 2A's 168,750, and the eligible
     * dividend deducted under s. 112(1): taxable income 218,000.
     */
    @Test
    void schedule1FromTheBooks() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(200_000))
                        .amortization(dollars(10_000))
                        .mealsAndEntertainment(dollars(8_000))
                        .longHaulTruckDriverMeals(dollars(5_000))
                        .donations(dollars(3_000))
                        .capitalCostAllowance(dollars(12_000))
                        .interest(dollars(6_000))
                        .investmentExpenses(dollars(1_000))
                        .capitalGains(dollars(20_000))
                        .incomeTaxes(dollars(30_000))
                        .build())
                .dividendsReceived(List.of(
                        dividend(4_000, CorporateTaxCase.DividendType.ELIGIBLE, false),
                        dividend(2_500, CorporateTaxCase.DividendType.CAPITAL, false)))
                .build();
        assertThat(spine(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_1.A", "201500"),
                        Map.entry("SCHEDULE_1.101", "30000"),
                        Map.entry("SCHEDULE_1.104", "10000"),
                        Map.entry("SCHEDULE_1.112", "3000"),
                        Map.entry("SCHEDULE_1.113", "10000"),
                        Map.entry("SCHEDULE_1.121", "5000"),
                        Map.entry("SCHEDULE_1.500", "58000"),
                        Map.entry("SCHEDULE_1.401", "20000"),
                        Map.entry("SCHEDULE_1.402", "2500"),
                        Map.entry("SCHEDULE_1.403", "12000"),
                        Map.entry("SCHEDULE_1.510", "34500"),
                        Map.entry("SCHEDULE_1.C", "225000"),
                        Map.entry("SCHEDULE_2.2A", "168750"),
                        Map.entry("SCHEDULE_2.2H", "3000"),
                        Map.entry("SCHEDULE_2.280", "0"),
                        Map.entry("T2.300", "225000"),
                        Map.entry("T2.311", "3000"),
                        Map.entry("T2.320", "4000"),
                        Map.entry("T2.360", "218000"))));
    }

    /**
     * Schedule 4: the loss of 21 years before has expired (s. 111(1)(a)); the net capital losses are claimed to s.
     * 3(b)'s 4,000 (s. 111(1.1)), 8,000 of capital losses in full; the dividend of 50,000 is deducted; 25,000 of income
     * is left for the non-capital losses, taken from the oldest, the 40,000 of 3 years before (s. 111(3)(b)).
     */
    @Test
    void schedule4CarriesLossesForward() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(25_000))
                        .capitalGains(dollars(8_000))
                        .build())
                .dividendsReceived(List.of(dividend(50_000, CorporateTaxCase.DividendType.NON_ELIGIBLE, true)))
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(byYear(21, 15_000), byYear(3, 40_000), byYear(1, 10_000)))
                        .capitalLosses(dollars(30_000))
                        .build())
                .build();
        assertThat(spine(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.300", "79000"),
                        Map.entry("T2.320", "50000"),
                        Map.entry("T2.331", "25000"),
                        Map.entry("T2.332", "4000"),
                        Map.entry("T2.360", "0"),
                        Map.entry("SCHEDULE_4.1M", "0"),
                        Map.entry("SCHEDULE_4.1N", "65000"),
                        Map.entry("SCHEDULE_4.100", "15000"),
                        Map.entry("SCHEDULE_4.102", "50000"),
                        Map.entry("SCHEDULE_4.130", "25000"),
                        Map.entry("SCHEDULE_4.180", "25000"),
                        Map.entry("SCHEDULE_4.200", "30000"),
                        Map.entry("SCHEDULE_4.225", "8000"),
                        Map.entry("SCHEDULE_4.280", "22000"))));
        assertThat(byYear(schedule4(c).nonCapitalCarriedForward())).containsExactly("2: 10000.00", "4: 15000.00");
    }

    /**
     * A loss year: s. 3 gives nil income from 30,000 of income and 60,000 of loss; s. 111(8)'s non-capital loss is
     * the 60,000 and the 20,000 deductible under s. 112 less the 30,000: 50,000. 5,000 goes against Part IV (line
     * 135), 30,000 back a year and only the 15,000 left back two; the 6,000 capital loss stays whole (no gain to
     * claim it against).
     */
    @Test
    void schedule4CarriesALossBack() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(-60_000))
                        .interest(dollars(10_000))
                        .capitalGains(dollars(-6_000))
                        .build())
                .dividendsReceived(List.of(dividend(20_000, CorporateTaxCase.DividendType.ELIGIBLE, true)))
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLossesForPartIV(dollars(5_000))
                        .nonCapitalCarryBack(List.of(dollars(30_000), dollars(50_000), dollars(0)))
                        .build())
                .build();
        assertThat(spine(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_1.C", "-30000"),
                        Map.entry("SCHEDULE_1.111", "6000"),
                        Map.entry("T2.360", "0"),
                        Map.entry("SCHEDULE_4.1M", "-50000"),
                        Map.entry("SCHEDULE_4.110", "50000"),
                        Map.entry("SCHEDULE_4.135", "5000"),
                        Map.entry("SCHEDULE_4.1R", "45000"),
                        Map.entry("SCHEDULE_4.901", "30000"),
                        Map.entry("SCHEDULE_4.902", "15000"),
                        Map.entry("SCHEDULE_4.903", "0"),
                        Map.entry("SCHEDULE_4.180", "0"),
                        Map.entry("SCHEDULE_4.210", "6000"),
                        Map.entry("SCHEDULE_4.280", "6000"))));
    }

    /**
     * Design A9: the same loss year asking for $80,000 back against the $45,000 left, $2,000 more back for Part IV tax
     * (line 912) after it, and $10,000 of capital loss back to the second year against the year's $6,000: each granted
     * in the lines' order up to its loss (s. 111(1)(a), (b)), $35,000, the $2,000 (lines 901 to 903 took the loss
     * first) and $4,000 cut, each the warning's amount for its kind.
     */
    @Test
    void aCarryBackPastTheLossIsCut() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(-60_000))
                        .interest(dollars(10_000))
                        .capitalGains(dollars(-6_000))
                        .build())
                .dividendsReceived(List.of(dividend(20_000, CorporateTaxCase.DividendType.ELIGIBLE, true)))
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLossesForPartIV(dollars(5_000))
                        .nonCapitalCarryBack(List.of(dollars(30_000), dollars(50_000), dollars(0)))
                        .nonCapitalCarryBackForPartIV(List.of(dollars(0), dollars(2_000), dollars(0)))
                        .capitalCarryBack(List.of(dollars(0), dollars(10_000), dollars(0)))
                        .build())
                .build();
        var schedule4 = CorporateTaxModel.file(c).schedule4();

        assertThat(schedule4.capitalCarryBack2()).isEqualByComparingTo("6000");
        assertThat(schedule4.nonCapitalCarryBackForPartIV2()).isEqualByComparingTo("0");
        assertThat(schedule4.nonCapitalCarryBackCut()).isEqualByComparingTo("35000");
        assertThat(schedule4.partIVCarryBackCut()).isEqualByComparingTo("2000");
        assertThat(schedule4.capitalCarryBackCut()).isEqualByComparingTo("4000");
    }

    /**
     * A year with 12,000 of a later year's loss carried back to it on that year's lines 901 to 903 and 5,000 of its
     * own from two years before: a 30,000 portfolio dividend deducted under s. 112 leaves taxable income nil, so line
     * 130 is nil. Of the 17,000 asked against Part IV, s. 186(1)(d) takes a later year's loss only "as it claims",
     * which the loss year does on lines 911 to 913: line 135 is the 5,000 of its own, and the 12,000 closes the year.
     */
    @Test
    void aLossCarriedBackToReduceTaxableIncomeIsNoPartOfLine135() {
        var c = CorporateTaxCase.builder()
                .dividendsReceived(List.of(dividend(30_000, CorporateTaxCase.DividendType.ELIGIBLE, false)))
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(byYear(2, 5_000), byYear(1, 12_000)))
                        .nonCapitalLossesCarriedBack(dollars(12_000))
                        .nonCapitalLossClaim(dollars(0))
                        .nonCapitalLossesForPartIV(dollars(17_000))
                        .build())
                .build();
        assertThat(spine(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.360", "0"),
                        Map.entry("SCHEDULE_4.102", "17000"),
                        Map.entry("SCHEDULE_4.1P", "17000"),
                        Map.entry("SCHEDULE_4.130", "0"),
                        Map.entry("SCHEDULE_4.135", "5000"),
                        Map.entry("SCHEDULE_4.1R", "12000"),
                        Map.entry("SCHEDULE_4.180", "12000"))));
    }

    /**
     * The same carried-back 12,000 in a year with a 20,000 loss of its own and nothing earlier: line 135's 8,000 can
     * only be the year's own loss (s. 186(1)(c)), which s. 111(3)(a)(ii) then keeps from its carry-back, so of the
     * 20,000 asked back a year 12,000 is granted and 8,000 cut.
     */
    @Test
    void line135FromTheYearsOwnLossLeavesLessToCarryBack() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(-20_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(byYear(1, 12_000)))
                        .nonCapitalLossesCarriedBack(dollars(12_000))
                        .nonCapitalLossClaim(dollars(0))
                        .nonCapitalLossesForPartIV(dollars(8_000))
                        .nonCapitalCarryBack(List.of(dollars(20_000), dollars(0), dollars(0)))
                        .build())
                .build();
        assertThat(spine(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.110", "20000"),
                        Map.entry("SCHEDULE_4.1P", "32000"),
                        Map.entry("SCHEDULE_4.135", "8000"),
                        Map.entry("SCHEDULE_4.1R", "24000"),
                        Map.entry("SCHEDULE_4.901", "12000"),
                        Map.entry("SCHEDULE_4.180", "12000"))));
        assertThat(schedule4(c).nonCapitalCarryBackCut()).isEqualByComparingTo("8000");
        assertThat(byYear(schedule4(c).nonCapitalCarriedForward())).containsExactly("2: 12000.00");
    }

    /**
     * Schedule 2: the gift of 6 years before has expired (s. 110.1(1)(a)); 2A is 75% of 40,000 of income, so 30,000
     * of the 45,000 available is deducted, the 20,000 of 5 years before first.
     */
    @Test
    void schedule2LimitsGifts() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(15_000))
                        .donations(dollars(25_000))
                        .build())
                .gifts(CorporateTaxCase.Gifts.builder()
                        .carriedForward(List.of(byYear(6, 10_000), byYear(5, 20_000)))
                        .build())
                .build();
        assertThat(spine(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_2.1A", "30000"),
                        Map.entry("SCHEDULE_2.239", "10000"),
                        Map.entry("SCHEDULE_2.240", "20000"),
                        Map.entry("SCHEDULE_2.210", "25000"),
                        Map.entry("SCHEDULE_2.1D", "45000"),
                        Map.entry("SCHEDULE_2.2A", "30000"),
                        Map.entry("SCHEDULE_2.2H", "30000"),
                        Map.entry("SCHEDULE_2.260", "30000"),
                        Map.entry("SCHEDULE_2.280", "15000"),
                        Map.entry("T2.360", "10000"))));
        assertThat(byYear(schedule2(c).carriedForward())).containsExactly("1: 15000.00");
    }

    static BigDecimal dollars(long dollars) {
        return BigDecimal.valueOf(dollars);
    }

    static CorporateTaxCase.DividendReceived dividend(
            long dollars, CorporateTaxCase.DividendType type, boolean connected) {
        return CorporateTaxCase.DividendReceived.builder()
                .amount(dollars(dollars))
                .type(type)
                .connected(connected)
                .build();
    }

    private static CorporateTaxCase.ByYear byYear(int yearsBefore, long dollars) {
        return CorporateTaxCase.ByYear.builder()
                .yearsBefore(yearsBefore)
                .amount(dollars(dollars))
                .build();
    }

    private static List<String> byYear(List<CorporateTaxCase.ByYear> pool) {
        return pool.stream()
                .map(v -> v.yearsBefore() + ": " + Amounts.cents(v.amount()))
                .toList();
    }

    /** The spine's lines, as the comparison names them. */
    private static Map<String, String> spine(CorporateTaxCase c) {
        var schedule1 = Schedule1.of(c);
        var taxableIncome = TaxableIncome.of(c, schedule1);
        return CorporateTaxModel.lines(List.of(
                schedule1,
                taxableIncome,
                Schedule2.of(c, schedule1, taxableIncome),
                Schedule4.of(c, schedule1, taxableIncome)));
    }

    private static Schedule2.Lines schedule2(CorporateTaxCase c) {
        var schedule1 = Schedule1.of(c);
        return Schedule2.of(c, schedule1, TaxableIncome.of(c, schedule1));
    }

    private static Schedule4.Lines schedule4(CorporateTaxCase c) {
        var schedule1 = Schedule1.of(c);
        return Schedule4.of(c, schedule1, TaxableIncome.of(c, schedule1));
    }

    /** The lines as the comparison writes them, to the cent. */
    static Map<String, String> lines(Map<String, String> dollars) {
        var cents = new LinkedHashMap<String, String>();
        dollars.forEach((line, amount) -> cents.put(line, Amounts.cents(new BigDecimal(amount))));
        return cents;
    }
}
