package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.dollars;
import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.lines;

import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxEngine;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Group (2)'s schedules, each case worked by hand from the Act and the T2 before the model ran. */
class PartIHandWorkedTest implements WithAssertions {

    /**
     * 300,000 of active business income and 40,000 of interest. Last year's 80,000 of adjusted aggregate investment
     * income grinds the limit by 500,000/500,000 × 5 × 30,000 = 150,000 (s. 125(5.1)(b)), leaving 350,000, more than the
     * 300,000 eligible: the deduction is 19% of it, 57,000. s. 123.3: 10 2/3% of the lesser of 40,000 and 340,000 less
     * 300,000, $4,266.67 written $4,267 (each line in whole dollars, re-worked at the lines 2026-11-16). No full rate
     * taxable income is left (s. 123.4(1)). Part I: 129,200 + 4,267 - 57,000 - 34,000.
     */
    @Test
    void anActiveBusinessWithInterest() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(300_000))
                        .interest(dollars(40_000))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .adjustedAggregateInvestmentIncomeLastYear(dollars(80_000))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.360", "340000"),
                        Map.entry("SCHEDULE_7.092", "40000"),
                        Map.entry("SCHEDULE_7.745", "40000"),
                        Map.entry("SCHEDULE_7.DD", "300000"),
                        Map.entry("T2.400", "300000"),
                        Map.entry("T2.405", "340000"),
                        Map.entry("T2.410", "500000"),
                        Map.entry("T2.415", "0"),
                        Map.entry("T2.417", "80000"),
                        Map.entry("T2.422", "150000"),
                        Map.entry("T2.426", "350000"),
                        Map.entry("T2.428", "350000"),
                        Map.entry("T2.430", "57000"),
                        Map.entry("T2.550", "129200"),
                        Map.entry("T2.604", "4267"),
                        Map.entry("T2.608", "34000"),
                        Map.entry("T2.638", "0"),
                        Map.entry("T2.700", "42467"))));
    }

    /**
     * Associated, with 40% of the limit under the agreement: 200,000, 10,000 of it assigned away (s. 125(3.1)), so
     * s. 125(5.1)'s A is 190,000. The group's taxable capital, 20 and 10 million, makes B 0.225% × 20 million = 45,000
     * and the reduction 190,000 × 45,000 / 90,000 = 95,000 (s. 125(5.1)(a) C(iii)); the group's 110,000 of investment
     * income makes 190,000/500,000 × 5 × 60,000 = 114,000, the greater. Line 426 is 200,000 less it, 86,000, line 428
     * 76,000 (A less the grind): the least, the deduction 14,440, and the 74,000 left of 150,000 has the general
     * reduction, 9,620.
     */
    @Test
    void anAssociatedCorporationsReducedLimit() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(150_000))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .associated(true)
                        .agreementShare(new BigDecimal("0.4"))
                        .agreementTotal(BigDecimal.ONE)
                        .taxableCapitalLastYear(dollars(20_000_000))
                        .associatesTaxableCapital(dollars(10_000_000))
                        .adjustedAggregateInvestmentIncomeLastYear(dollars(60_000))
                        .associatesAdjustedAggregateInvestmentIncome(dollars(50_000))
                        .businessLimitAssignments(java.util.Map.of(
                                "recipient",
                                com.jagsits.financial.common.specification.corporate.BusinessLimitAssignments.Assignment
                                        .builder()
                                        .incomePaid(dollars(10_000))
                                        .incomeProvidedDirectly(dollars(10_000))
                                        .deductibleAgainstSpecifiedIncome(java.math.BigDecimal.ZERO)
                                        .amount(dollars(10_000))
                                        .build()))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_23.4", "500000"),
                        Map.entry("SCHEDULE_23.5", "40"),
                        Map.entry("SCHEDULE_23.6", "200000"),
                        Map.entry("T2.410", "200000"),
                        Map.entry("T2.415", "45000"),
                        Map.entry("T2.417", "110000"),
                        Map.entry("T2.422", "114000"),
                        Map.entry("T2.426", "86000"),
                        Map.entry("T2.515", "10000"),
                        Map.entry("T2.428", "76000"),
                        Map.entry("T2.430", "14440"),
                        Map.entry("T2.638", "9620"),
                        Map.entry("T2.700", "17940"))));
    }

    /** No agreement filed (s. 125(2)), or one over 100% (s. 125(3)(b)): nil. */
    @Test
    void anAssociatedCorporationWithoutAValidAgreement() {
        var none = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .build())
                .association(
                        CorporateTaxCase.Association.builder().associated(true).build())
                .build();
        var over = none.toBuilder()
                .association(none.association().toBuilder()
                        .agreementShare(new BigDecimal("0.6"))
                        .agreementTotal(new BigDecimal("1.01"))
                        .build())
                .build();
        for (var c : new CorporateTaxCase[] {none, over}) {
            assertThat(CorporateTaxModel.compare(c))
                    .containsAllEntriesOf(lines(Map.of("T2.410", "0", "T2.430", "0", "T2.700", "15000")));
        }
    }

    /**
     * A personal services business: 110,000 booked and 10,000 of s. 18(1)(p)'s expenses added back. None of it is
     * active business income; s. 123.5 adds 5% of 120,000, and the general reduction leaves it out (s. 123.4(1) (a)(iii)):
     * 45,600 + 6,000 - 12,000.
     */
    @Test
    void aPersonalServicesBusiness() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(110_000))
                        .deniedPersonalServicesExpenses(dollars(10_000))
                        .build())
                .personalServices(CorporateTaxCase.PersonalServices.builder()
                        .incorporatedEmployee(true)
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_1.296", "10000"),
                        Map.entry("T2.360", "120000"),
                        Map.entry("SCHEDULE_7.520", "120000"),
                        Map.entry("T2.400", "0"),
                        Map.entry("T2.430", "0"),
                        Map.entry("T2.432", "120000"),
                        Map.entry("T2.555", "120000"),
                        Map.entry("T2.560", "6000"),
                        Map.entry("T2.638", "0"),
                        Map.entry("T2.700", "39600"))));
        var employing = c.toBuilder()
                .personalServices(c.personalServices().toBuilder()
                        .moreThanFiveFullTimeEmployees(true)
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(employing))
                .containsAllEntriesOf(lines(Map.of("SCHEDULE_1.296", "0", "T2.400", "110000", "T2.560", "0")));
    }

    /**
     * s. 125(5)(b): 184 days, so 500,000 × 184 / 365 = 252,054.79, written $252,055; the deduction 19% of it, 47,890.45,
     * written $47,890 (re-worked at the lines 2026-11-16).
     */
    @Test
    void aShortYearsLimit() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-07-01"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(400_000))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.of("T2.410", "252055", "T2.430", "47890")));
    }

    /**
     * 20,000 of foreign income with 3,000 of its tax. For line 405, without s. 123.3: 120,000 × 28% = 33,600, its
     * 20,000/120,000 is 5,600, so the whole 3,000; 405 is 120,000 - 3,000 × 100/28, $109,285.71 written $109,286. With
     * s. 123.3's 2,133.33 (written $2,133) the limit is higher still: 632 is 3,000 (s. 126(1)). Part I: 45,600 + 2,133 -
     * 19,000 - 12,000 - 3,000 (re-worked at the lines 2026-11-16).
     */
    @Test
    void aForeignTaxCredit() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .foreignNonBusinessIncome(dollars(20_000))
                        .foreignNonBusinessTaxPaid(dollars(3_000))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_7.079", "20000"),
                        Map.entry("T2.405", "109286"),
                        Map.entry("T2.430", "19000"),
                        Map.entry("T2.604", "2133"),
                        Map.entry("T2.632", "3000"),
                        Map.entry("T2.638", "0"),
                        Map.entry("T2.700", "13733"))));
    }

    /**
     * 2,000 of active business income, 10,000 of foreign income with 5,000 of its tax, and a rental loss of 6,000: net
     * income and taxable income 6,000, aggregate investment income 4,000. Line 405, without s. 123.3: 6,000 × 28% =
     * 1,680, the proportion 10,000/6,000 above one, so the credit is 1,680 and 405 is 6,000 - 1,680 × 100/28 = nil: no
     * small business deduction, so none deducted for next year's tests (s. 157(1.2)(c), s. 248(1) "balance-due day"
     * (d)(i)(A)); the model's 100/28, rounded to 34 digits, had left 1E-30 and a deduction of 1.9E-31, found by the
     * 20,000-case comparison. s. 123.3: 10 2/3% of 4,000 = 426.67, written $427; full rate taxable income 6,000 - 4,000
     * = 2,000, its reduction 13% = 260. The tax otherwise payable is 2,280 + 427 - 600 = 2,107 and s. 126(1) allows all
     * of it (the proportion's 3,511.67 is more); the claim is what the general reduction leaves, 2,107 - 260 = 1,847,
     * so Part I is nil (re-worked at the lines 2026-11-16; the claim given, 2026-11-22).
     */
    @Test
    void aForeignTaxCreditClaimedUpToTheTaxLeft() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(2_000))
                        .foreignNonBusinessIncome(dollars(10_000))
                        .foreignNonBusinessTaxPaid(dollars(5_000))
                        .rentalIncome(dollars(-6_000))
                        .build())
                .foreignTaxCredit(dollars(1_847))
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.360", "6000"),
                        Map.entry("T2.405", "0"),
                        Map.entry("T2.430", "0"),
                        Map.entry("T2.604", "427"),
                        Map.entry("T2.608", "600"),
                        Map.entry("T2.632", "1847"),
                        Map.entry("T2.638", "260"),
                        Map.entry("T2.700", "0"))));
        var t2 = CorporateTaxModel.file(c);
        assertThat(t2.smallBusinessDeduction().smallBusinessDeduction()).isZero();
        assertThat(CorporateTaxModel.lines(t2)).containsEntry("OPENING.SMALL_BUSINESS_DEDUCTION_CLAIMED", "0.00");
        assertThat(CorporateTaxEngine.compare(c)).containsEntry("OPENING.SMALL_BUSINESS_DEDUCTION_CLAIMED", "0.00");
    }

    /**
     * s. 89(1) "adjusted taxable income" B from the amount deducted under s. 125(1), line 430 as written. 300,000 of
     * active business income, associated with 20.0006% of the limit: line 410 $100,003, the least. Line 430: 19% of it,
     * $19,000.57, written $19,001; B = 19,001 × 100/19 = $100,005.26, line 130 $100,005; line 150 300,000 − 100,005 =
     * $199,995; line 190 72% of it, $143,996.40, $143,996 (the form's least would give $199,997 and $143,998). At
     * 20.0002%, $100,001: line 430 $19,000.19, $19,000; B $100,000; line 150 $200,000, line 190 $144,000.
     */
    @Test
    void theGripsAdjustedTaxableIncomeTakesTheDeductionAsWritten() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(300_000))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .associated(true)
                        .agreementShare(new BigDecimal("0.200006"))
                        .agreementTotal(new BigDecimal("0.200006"))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.410", "100003"),
                        Map.entry("T2.430", "19001"),
                        Map.entry("SCHEDULE_53.110", "300000"),
                        Map.entry("SCHEDULE_53.130", "100005"),
                        Map.entry("SCHEDULE_53.140", "0"),
                        Map.entry("SCHEDULE_53.150", "199995"),
                        Map.entry("SCHEDULE_53.190", "143996"))));
        var whole = c.toBuilder()
                .association(c.association().toBuilder()
                        .agreementShare(new BigDecimal("0.200002"))
                        .agreementTotal(new BigDecimal("0.200002"))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(whole))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.410", "100001"),
                        Map.entry("T2.430", "19000"),
                        Map.entry("SCHEDULE_53.130", "100000"),
                        Map.entry("SCHEDULE_53.150", "200000"),
                        Map.entry("SCHEDULE_53.190", "144000"))));
    }

    /**
     * s. 111(1.1)(a), worked by hand from its words: two earlier loss years, the fourth year back's $9,000 at three
     * quarters and the second's $30,000 at two thirds, against $20,000 of capital gains ($10,000 taxable at the year's
     * one half, B). Each can give line 332 its balance × B/C: $6,000 and $22,500. Line 332 is the lesser of s. 3(b)'s
     * $10,000 and their $28,500: $10,000, the oldest first (s. 111(3)(b)(ii)): $6,000 of the older, using up its A =
     * 6,000 × 0.75/0.5 = $9,000, all of it; $4,000 of the newer, A = 4,000 × (2/3)/(1/2) = $5,333.33 (at the cent),
     * $24,666.67 left of it. Line 200, in full, is 9,000/0.75 + 30,000/(2/3) = $57,000; line 225 line 332 over B,
     * $20,000; line 280 $37,000. Next year's net capital losses: the newer's $24,666.67 alone.
     */
    @Test
    void netCapitalLossesEachAtItsLossYearsRate() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(20_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .earlierNetCapitalLosses(List.of(
                                CorporateTaxCase.NetCapitalLoss.builder()
                                        .yearsBefore(4)
                                        .amount(dollars(9_000))
                                        .inclusionRate(new BigDecimal("0.75"))
                                        .build(),
                                CorporateTaxCase.NetCapitalLoss.builder()
                                        .yearsBefore(2)
                                        .amount(dollars(30_000))
                                        .inclusionRate(new BigDecimal("0.6666666666666667"))
                                        .build()))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(c);
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.332", "10000"),
                        Map.entry("SCHEDULE_4.200", "57000"),
                        Map.entry("SCHEDULE_4.225", "20000"),
                        Map.entry("SCHEDULE_4.280", "37000"),
                        Map.entry("OPENING.NET_CAPITAL_LOSSES", "24666.67"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(k -> k.claimed().toPlainString())
                .containsExactly("9000.00", "5333.33");
    }

    /**
     * A loss year's rate as the request gives it, a decimal: $2,000.10 at 0.6667 (s. 111(1.1)(a) C), the year's B one
     * half, the taxable capital gains $10,000. At the year's rate it gives 2,000.10 × 0.5/0.6667 = $1,500 exactly, all
     * of which line 332 takes, using up A = 1,500 × 0.6667/0.5 = $2,000.10, the whole balance. Line 200, in full, is
     * 2,000.10/0.6667 = $3,000 exactly; line 225 line 332 over B, $3,000; line 280 nil.
     */
    @Test
    void aLossYearsRateIsTheDecimalGiven() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(20_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .earlierNetCapitalLosses(List.of(CorporateTaxCase.NetCapitalLoss.builder()
                                .yearsBefore(2)
                                .amount(new BigDecimal("2000.10"))
                                .inclusionRate(new BigDecimal("0.6667"))
                                .build()))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(c);
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.332", "1500"),
                        Map.entry("SCHEDULE_4.200", "3000"),
                        Map.entry("SCHEDULE_4.225", "3000"),
                        Map.entry("SCHEDULE_4.280", "0"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(k -> k.claimed().toPlainString())
                .containsExactly("2000.10");
    }

    /**
     * Line 332's part from each balance is worked exactly: $12,206.90 at 0.6 (four years back) and $4.01 at 3/4 (two
     * back), the year's B one half, a claim of $20,350 in full, line 332 $10,175 (the balances give $10,175.09 at the
     * year's rate). The older gives 12,206.90 × 0.5/0.6 = $10,172.41666…, all of it taken; $2.58333… is left for the
     * newer, A = 2.58333… × 0.75/0.5 = $3.875 exactly, $3.88 at the cent, half up, leaving $0.13 (at the working
     * precision the repeating decimal had made it $3.87499…, $3.87).
     */
    @Test
    void aBalancesPartAtTheYearsRateIsExact() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(40_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalLossClaim(dollars(20_350))
                        .earlierNetCapitalLosses(List.of(
                                CorporateTaxCase.NetCapitalLoss.builder()
                                        .yearsBefore(4)
                                        .amount(new BigDecimal("12206.90"))
                                        .inclusionRate(new BigDecimal("0.6"))
                                        .build(),
                                CorporateTaxCase.NetCapitalLoss.builder()
                                        .yearsBefore(2)
                                        .amount(new BigDecimal("4.01"))
                                        .inclusionRate(new BigDecimal("0.75"))
                                        .build()))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(c);
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(Map.entry("T2.332", "10175"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(k -> k.claimed().toPlainString())
                .containsExactly("12206.90", "3.88");
    }

    /**
     * A subsidiary's net capital loss its winding-up deems the parent's for the parent's year in which the loss year
     * ended (s. 88(1.2)) is taken in that year's place, the oldest first (s. 111(3)(b)(ii)), the parent's own earlier
     * balance kept beside it: the parent's own $300 at 3/4 three years back, the subsidiary's $500 at one half deemed of
     * two years back. The year's B one half, a claim of $1,000 in full, line 332 $500. The older, the parent's own, gives
     * 300 × 0.5/0.75 = $200, all of it taken (A $300); $300 is left for the subsidiary's, A = 300 × 0.5/0.5 = $300,
     * leaving $200 of it. Line 200 is the parent's own in full, 300/0.75 = $400; line 205 the subsidiary's, $1,000; line
     * 225 $1,000; line 280 $400. Taken newest first, the subsidiary's would have given all $500 and left the parent's
     * $300 whole.
     */
    @Test
    void aSubsidiarysNetCapitalLossTakesItsYearsPlace() {
        var t2 = CorporateTaxModel.file(
                withNetCapitalLosses(netCapitalLoss(3, "300", "0.75"), netCapitalLoss(2, "500", "0.5")));
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.332", "500"),
                        Map.entry("SCHEDULE_4.200", "400"),
                        Map.entry("SCHEDULE_4.205", "1000"),
                        Map.entry("SCHEDULE_4.225", "1000"),
                        Map.entry("SCHEDULE_4.280", "400"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(
                        k -> k.balance().rate().toPlainString(),
                        k -> k.claimed().toPlainString())
                .containsExactly(tuple("0.75", "300.00"), tuple("0.5", "300.00"));
    }

    /**
     * A subsidiary's net capital loss deemed the parent's for a year the parent has its own balance of (s. 88(1.2)): one
     * net capital loss of the parent for that year, the two summed, deducted at the parent's fraction for the loss year
     * (s. 111(1.1)(a) C: "in respect of the taxpayer for the loss year"), so at one rate the order within the year
     * changes nothing. The parent's own $300 at one half and the subsidiary's $500, deemed of the same year two years
     * back, at 3/4 in the subsidiary's own year: at the parent's one half, line 205 $1,000 in full; line 332 $500 takes
     * the parent's $300 and $200 of the subsidiary's; the year's balance carried forward $300.
     */
    @Test
    void aSubsidiarysNetCapitalLossOfTheParentsOwnYearIsSummedWithIt() {
        var t2 = CorporateTaxModel.file(
                withNetCapitalLosses(netCapitalLoss(2, "300", "0.5"), netCapitalLoss(2, "500", "0.75")));
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.332", "500"),
                        Map.entry("SCHEDULE_4.200", "600"),
                        Map.entry("SCHEDULE_4.205", "1000"),
                        Map.entry("SCHEDULE_4.280", "600"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(k -> k.claimed().toPlainString())
                .containsExactly("300.00", "200.00");
        assertThat(t2.schedule4().netCapitalLossesClosing().stream()
                        .filter(b -> b.amount().signum() > 0)
                        .map(b -> b.lossYear() + " "
                                + b.amount().stripTrailingZeros().toPlainString()))
                .containsExactly(t2.schedule4()
                                .netCapitalLossesClaimed()
                                .getFirst()
                                .balance()
                                .lossYear() + " 300");
    }

    /**
     * The year after a winding-up commenced in the parent's year of receipt (CorporateTaxComparisonTest's), worked by
     * hand from the Act: the parent's years end June 30, this one 2027-07-01 to 2028-06-30. Carried in, its own $500 of
     * 2024-06-30 and $700 of 2026-06-30 at one half, and the subsidiary's deemed its own (s. 88(1.2)): $800 at 3/4 of
     * 2024-06-30 and $1,200 at one half of 2027-06-30. The subsidiary's 2024-06-30 balance is of a year the parent has
     * its own of: one net capital loss of the parent's for it, at the parent's one half (s. 111(1.1)(a) C, "in respect
     * of the taxpayer for the loss year"). $5,000 of gains, $3,000 claimed in full, line 332 $1,500, the oldest year
     * first (s. 111(3)(b)(ii)): 2024-06-30's $500 and $800 whole (A $500 and $800), leaving $200 for 2026-06-30's, A
     * $200, $500 left; 2027-06-30's untouched. Line 200 its own in full, $2,400; line 205 the subsidiary's, 1,600 +
     * 2,400, $4,000; line 225 $3,000; line 280 $3,400.
     */
    @Test
    void theYearAfterTakesEachInItsYearsOrder() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-07-01"))
                .taxYearEnd(LocalDate.parse("2028-06-30"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(5_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalLossClaim(dollars(3_000))
                        .earlierNetCapitalLosses(
                                List.of(netCapitalLoss(4, "500", "0.5"), netCapitalLoss(2, "700", "0.5")))
                        .netCapitalLossesTransferred(
                                List.of(netCapitalLoss(4, "800", "0.75"), netCapitalLoss(1, "1200", "0.5")))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(c);
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.332", "1500"),
                        Map.entry("SCHEDULE_4.200", "2400"),
                        Map.entry("SCHEDULE_4.205", "4000"),
                        Map.entry("SCHEDULE_4.225", "3000"),
                        Map.entry("SCHEDULE_4.280", "3400"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(
                        k -> k.balance().lossYear().toString(), k -> k.claimed().toPlainString())
                .containsExactly(
                        tuple("2024-06-30", "500.00"),
                        tuple("2024-06-30", "800.00"),
                        tuple("2026-06-30", "200.00"),
                        tuple("2027-06-30", "0"));
        assertThat(t2.schedule4().netCapitalLossesClosing().stream()
                        .filter(b -> b.amount().signum() > 0)
                        .map(b -> b.lossYear() + " "
                                + b.amount().stripTrailingZeros().toPlainString()))
                .containsExactly("2026-06-30 500", "2027-06-30 1200");
    }

    /**
     * A subsidiary's net capital loss at its own 3/4 deemed of a year the parent has no balance of: C is the parent's
     * fraction for that year (s. 111(1.1)(a), "in respect of the taxpayer for the loss year"), one half, not the
     * subsidiary's. Worked by hand: the parent's years end June 30, this one 2027-07-01 to 2028-06-30; its own $500 of
     * 2024-06-30 at one half and the subsidiary's $900 of 2025-06-30. $5,000 of gains, $2,000 claimed in full, line 332
     * $1,000: 2024-06-30's $500 whole, then $500 of 2025-06-30's at B/C = 1, A $500, $400 left. Line 200 $1,000, line
     * 205 $900 ÷ 1/2 = $1,800, line 225 $2,000, line 280 $800. At the subsidiary's 3/4 it would be A $750, line 205
     * $1,200, line 280 $200.
     */
    @Test
    void aSubsidiarysLossOfAYearTheParentHasNoneOfIsAtTheParentsFraction() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-07-01"))
                .taxYearEnd(LocalDate.parse("2028-06-30"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(5_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalLossClaim(dollars(2_000))
                        .earlierNetCapitalLosses(List.of(netCapitalLoss(4, "500", "0.5")))
                        .netCapitalLossesTransferred(List.of(netCapitalLoss(3, "900", "0.75")))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(c);
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.332", "1000"),
                        Map.entry("SCHEDULE_4.200", "1000"),
                        Map.entry("SCHEDULE_4.205", "1800"),
                        Map.entry("SCHEDULE_4.225", "2000"),
                        Map.entry("SCHEDULE_4.280", "800"))));
        assertThat(t2.schedule4().netCapitalLossesClaimed())
                .extracting(
                        k -> k.balance().lossYear().toString(), k -> k.claimed().toPlainString())
                .containsExactly(tuple("2024-06-30", "500.00"), tuple("2025-06-30", "500.00"));
    }

    /**
     * A wound-up subsidiary's row keyed by this year's own end (its loss year ended in it): a loss of this year's (s.
     * 88(1.1)(c), (1.2)), which Part I deducts only in the years before and after it (s. 111(1)(a), (b)); Schedule 4
     * shows it transferred (lines 105, 205), applies none of it (lines 130 and 225 are losses "of previous tax years")
     * and carries it forward with the year's own (lines 180, 280). Worked by hand: $4,000 of non-capital loss and $900
     * of net capital loss at one half of this year, beside $1,000 of last year's non-capital loss and $300 of net
     * capital loss: line 105 $5,000, line 130 $1,000 (the most, no claim given), line 180 $4,000; line 205 $600 + $1,800,
     * $2,400; line 332 $300 (the $1,000 claimed in full is $500, of which last year's $300 is there); the year's net
     * capital balance closing $900.
     */
    @Test
    void aSubsidiarysLossOfThisYearClosesTheYearWithItsOwn() {
        var given = withNetCapitalLosses(netCapitalLoss(9, "0", "0.5"), netCapitalLoss(1, "300", "0.5"));
        var c = given.toBuilder()
                .losses(given.losses().toBuilder()
                        .netCapitalLossesTransferred(
                                List.of(netCapitalLoss(1, "300", "0.5"), netCapitalLoss(0, "900", "0.5")))
                        .nonCapitalTransferred(List.of(byYear(1, 1_000), byYear(0, 4_000)))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(c);
        assertThat(CorporateTaxModel.lines(t2))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.105", "5000"),
                        Map.entry("SCHEDULE_4.130", "1000"),
                        Map.entry("SCHEDULE_4.180", "4000"),
                        Map.entry("SCHEDULE_4.205", "2400"),
                        Map.entry("T2.332", "300"))));
        assertThat(t2.schedule4().netCapitalLossesClosing().stream()
                        .filter(b -> b.lossYear().equals(c.taxYearEnd()))
                        .map(b -> b.amount().stripTrailingZeros().toPlainString()))
                .contains("900");
    }

    /**
     * A subsidiary's non-capital loss deemed of this year against this year's Part IV: s. 88(1.1) reaches "the tax
     * payable under Part IV by the parent" and deems the loss "for the purposes of ... Part IV", so s. 186(1)(c)'s
     * "non-capital loss ... for the year" takes it though Part I can't. Worked by hand: a row with $2,000 of last year
     * and $5,000 of this year, $30,000 of portfolio dividends (not connected), $6,000 claimed against Part IV and none
     * under Part I. Line 105 $7,000; line 135 $6,000, last year's $2,000 first (s. 186(1)(d)), then $4,000 of this
     * year's (the subsidiary's part of the year's loss first, a planner's convention); line 180 $1,000, this year's.
     * Part IV: 38 1/3% of $30,000 less 38 1/3% of $6,000, $11,500 − $2,300 = $9,200.
     */
    @Test
    void aSubsidiarysLossOfThisYearAgainstPartIV() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .build())
                .dividendsReceived(List.of(new CorporateTaxCase.DividendReceived(
                        dollars(30_000), CorporateTaxCase.DividendType.NON_ELIGIBLE, null, false)))
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLossClaim(BigDecimal.ZERO)
                        .nonCapitalLossesForPartIV(dollars(6_000))
                        .nonCapitalTransferred(List.of(byYear(1, 2_000), byYear(0, 5_000)))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.105", "7000"),
                        Map.entry("SCHEDULE_4.130", "0"),
                        Map.entry("SCHEDULE_4.135", "6000"),
                        Map.entry("SCHEDULE_4.180", "1000"),
                        Map.entry("T2.712", "9200"))));
    }

    /**
     * A carry-back of a subsidiary's loss deemed of this year: the deeming serves "any taxation year commencing after
     * the commencement of the winding-up", and (1.1)(c), (d) say the loss "was not deductible by the parent ... for any
     * taxation year that commenced before the commencement": so of the three years before (s. 111(1)(a)), it reaches
     * only those that commenced after it. Worked by hand: 2027, calendar years, the winding-up commenced June 1, 2025;
     * the year's own business loss $3,000 and a row of $5,000 deemed of 2027. Asked: $6,000 to 2026 (line 901), $4,000
     * to 2025 (line 902). 2026 commenced after June 1, 2025: $6,000, the subsidiary's $5,000 first (the convention),
     * then $1,000 of the year's own; 2025 commenced before it: the year's own $2,000 left alone. Lines 105 $5,000, 110
     * $3,000, 901 $6,000, 902 $2,000, 180 nil.
     */
    @Test
    void aSubsidiarysLossOfThisYearCarriedBackOnlyToAYearAfterTheCommencement() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(-3_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalTransferred(List.of(byYear(0, 5_000)))
                        .windingUpCommenced(LocalDate.parse("2025-06-01"))
                        .nonCapitalCarryBack(List.of(dollars(6_000), dollars(4_000), BigDecimal.ZERO))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.105", "5000"),
                        Map.entry("SCHEDULE_4.110", "3000"),
                        Map.entry("SCHEDULE_4.901", "6000"),
                        Map.entry("SCHEDULE_4.902", "2000"),
                        Map.entry("SCHEDULE_4.180", "0"))));
    }

    /**
     * A subsidiary's net capital loss deemed of this year carried back: s. 88(1.2) deems it the parent's "for the
     * purposes of computing the taxable income of the parent for any taxation year commencing after the commencement of
     * the winding-up", for s. 111(1)(b), which deducts a loss in the three years before its own: so it reaches those of
     * them that commenced after the commencement, as the non-capital one does. Worked by hand: 2027, calendar years,
     * the winding-up commenced June 1, 2025; the year's own capital loss $1,000 (line 210) and $900 net deemed of 2027
     * ($1,800 in full, line 205). Asked in full: $2,000 to 2026 (line 951), $500 to 2025 (line 952). 2026 commenced
     * after the commencement: the subsidiary's $1,800 first (the engine's convention), then $200 of the year's own;
     * 2025 did not: $500 of the year's own $800 left. Line 280: $1,800 + $1,000 − $2,500 = $300; the year's closing net
     * capital balances: the subsidiary's nil, the year's own ($1,000 − $700) × 1/2 = $150. The year's own first would
     * have given line 951 $2,000 ($1,000 own, $1,000 deemed) and line 952 nil.
     */
    @Test
    void aSubsidiarysNetCapitalLossOfThisYearCarriedBackOnlyToAYearAfterTheCommencement() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(-1_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .netCapitalLossesTransferred(List.of(netCapitalLoss(0, "900", "0.5")))
                        .windingUpCommenced(LocalDate.parse("2025-06-01"))
                        .capitalCarryBack(List.of(dollars(2_000), dollars(500), BigDecimal.ZERO))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.205", "1800"),
                        Map.entry("SCHEDULE_4.210", "1000"),
                        Map.entry("SCHEDULE_4.951", "2000"),
                        Map.entry("SCHEDULE_4.952", "500"),
                        Map.entry("SCHEDULE_4.280", "300"))));
        assertThat(CorporateTaxModel.file(c).schedule4().netCapitalLossesClosing().stream()
                        .filter(b -> b.lossYear().equals(c.taxYearEnd()))
                        .map(b -> b.amount().stripTrailingZeros().toPlainString()))
                .containsExactlyInAnyOrder("0", "150");
    }

    /**
     * Two subsidiaries' net capital losses deemed of the year, each reaching by its own winding-up's commencement: s.
     * 88(1.2) deems "any net capital loss of the subsidiary" the parent's "for any taxation year commencing after the
     * commencement of the winding-up", the subsidiary's own. Worked by hand: 2027, calendar years; the year's own capital
     * loss $1,000 (line 210); a subsidiary outside the request whose winding-up commenced January 1, 2026, its $300 net
     * deemed of 2027 ($600 in full), and a group's subsidiary whose winding-up commenced June 1, 2025, its $100 net
     * ($200 in full): line 205 $800. Asked in full: $2,000 to 2026 (line 951), $500 to 2025 (line 952). 2026 began on
     * January 1, 2026, not after the outside one's commencement, but after the group's: its $200, then the year's own
     * $1,000, line 951 $1,200; 2025 commenced before both, and the own is spent: line 952 nil. Line 280: $1,000 + $800
     * − $1,200 = $600, the outside subsidiary's, whole. One commencement for both, the group's, would have given line
     * 951 $1,800.
     */
    @Test
    void twoSubsidiariesNetCapitalLossesOfThisYearEachReachByItsOwnCommencement() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(-1_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .netCapitalLossesTransferred(
                                List.of(netCapitalLoss(0, "300", "0.5"), netCapitalLoss(0, "100", "0.5")))
                        .windingUpCommenced(LocalDate.parse("2026-01-01"))
                        .receivedOfTheYear(new CorporateTaxCase.ReceivedOfTheYear(
                                LocalDate.parse("2025-06-01"), BigDecimal.ZERO, new BigDecimal("100")))
                        .capitalCarryBack(List.of(dollars(2_000), dollars(500), BigDecimal.ZERO))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.205", "800"),
                        Map.entry("SCHEDULE_4.210", "1000"),
                        Map.entry("SCHEDULE_4.951", "1200"),
                        Map.entry("SCHEDULE_4.952", "0"),
                        Map.entry("SCHEDULE_4.280", "600"))));
    }

    /**
     * Schedule 4's lines are whole dollars (Amounts.line): a deemed net capital loss of $8.06 ($16.12 in full, line 205
     * $16) asked back in full to the first previous year (2026, after the commencement) on a request of $50 net ($100
     * in full) goes back whole: line 951 $16, line 280 $16 − $16 = nil, the balance nil.
     */
    @Test
    void aSubsidiarysNetCapitalLossOfThisYearCarriedBackOnAWholeDollarLine() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .netCapitalLossesTransferred(List.of(netCapitalLoss(0, "8.06", "0.5")))
                        .windingUpCommenced(LocalDate.parse("2025-06-01"))
                        .netCapitalCarryBack(List.of(dollars(50), BigDecimal.ZERO, BigDecimal.ZERO))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.205", "16"),
                        Map.entry("SCHEDULE_4.951", "16"),
                        Map.entry("SCHEDULE_4.280", "0"))));
        assertThat(CorporateTaxModel.file(c).schedule4().netCapitalLossesClosing().stream()
                        .filter(b -> b.lossYear().equals(c.taxYearEnd()))
                        .allMatch(b -> b.amount().signum() == 0))
                .isTrue();
    }

    private static CorporateTaxCase.ByYear byYear(int yearsBefore, long amount) {
        return CorporateTaxCase.ByYear.builder()
                .yearsBefore(yearsBefore)
                .amount(dollars(amount))
                .build();
    }

    /** The parent's own balance {@code own}, the subsidiary's {@code transferred}; $40,000 of gains, $1,000 claimed. */
    private static CorporateTaxCase withNetCapitalLosses(
            CorporateTaxCase.NetCapitalLoss own, CorporateTaxCase.NetCapitalLoss transferred) {
        return CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .capitalGains(dollars(40_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalLossClaim(dollars(1_000))
                        .earlierNetCapitalLosses(List.of(own))
                        .netCapitalLossesTransferred(List.of(transferred))
                        .build())
                .build();
    }

    private static CorporateTaxCase.NetCapitalLoss netCapitalLoss(int yearsBefore, String amount, String rate) {
        return CorporateTaxCase.NetCapitalLoss.builder()
                .yearsBefore(yearsBefore)
                .amount(new BigDecimal(amount))
                .inclusionRate(new BigDecimal(rate))
                .build();
    }
}
