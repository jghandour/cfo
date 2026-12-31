package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.CapitalDividendAccountModel;
import com.jagsits.financial.common.specification.corporate.GripModel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Cases worked by hand from s. 83(2), 89(1), 184 and 185.1, and Schedules 53, 55 and 89, before any engine ran. */
class DividendAccountsModelTest implements WithAssertions {

    private static GripModel.Case operating(GripModel.Facts.FactsBuilder facts) {
        return GripModel.Case.builder()
                .taxableIncome(amount("600000"))
                .smallBusinessIncome(amount("500000"))
                .aggregateInvestmentIncome(amount("40000"))
                .eligibleDividendsReceived(amount("5000"))
                .eligibleDividendsPaid(amount("150000"))
                .facts(facts.gripPrior(amount("100000"))
                        .eligibleDividendsPaidPrior(amount("30000"))
                        .build())
                .build();
    }

    private static GripModel.Case operating() {
        return operating(GripModel.Facts.builder());
    }

    private static GripModel.Schedule55Lines schedule55(GripModel.Case c) {
        return GripModel.schedule55(c, GripModel.schedule53(c));
    }

    /**
     * $100,000 + 0.72 × ($600,000 − $500,000 − $40,000) + $5,000 − last year's $30,000 is $118,200; this year's
     * $150,000 of eligible dividends is $31,800 too much, 20% of it Part III.1.
     */
    @Test
    void anEligibleDividendOverThePoolBearsPartIII1() {
        var schedule53 = GripModel.schedule53(operating());
        var schedule55 = schedule55(operating());

        assertThat(cents(schedule53.adjustedTaxableIncome())).isEqualByComparingTo("60000.00");
        assertThat(cents(schedule53.afterTaxIncome())).isEqualByComparingTo("43200.00");
        assertThat(cents(schedule53.grip())).isEqualByComparingTo("118200.00");
        assertThat(cents(schedule55.excessiveDesignation())).isEqualByComparingTo("31800.00");
        assertThat(cents(schedule55.partIII1Tax())).isEqualByComparingTo("6360.00");
    }

    /** s. 185.1(2): the excess elected a separate non-eligible dividend, no Part III.1 and the pool's own amount paid. */
    @Test
    void theElectionMakesTheExcessOrdinary() {
        var lines = schedule55(operating(GripModel.Facts.builder().electedOrdinary(amount("31800"))));

        assertThat(lines.partIII1Tax()).isEqualByComparingTo("0");
        assertThat(cents(lines.eligibleDividendsPaidAfterElection())).isEqualByComparingTo("118200.00");
        assertThat(lines.excessiveDesignationAfterElection()).isEqualByComparingTo("0");
        assertThat(cents(lines.electedOrdinary())).isEqualByComparingTo("31800.00");
    }

    /**
     * s. 89(1) "excessive eligible dividend designation" (c), s. 185.1(1)(b): the whole dividend, at 30%, apart from
     * Schedule 55, whose (a) applies "unless paragraph (c) applies".
     */
    @Test
    void anArtificialDesignationIsAllExcessive() {
        var lines = schedule55(operating(GripModel.Facts.builder().artificial(true)).toBuilder()
                .eligibleDividendsPaid(amount("50000"))
                .build());

        assertThat(cents(lines.excessiveDesignation())).isEqualByComparingTo("0.00");
        assertThat(cents(lines.partIII1Tax())).isEqualByComparingTo("0.00");
        assertThat(cents(lines.artificialDesignation())).isEqualByComparingTo("50000.00");
        assertThat(cents(lines.artificialDesignationTax())).isEqualByComparingTo("15000.00");
        assertThat(cents(lines.partIII1TaxPayable())).isEqualByComparingTo("15000.00");
    }

    /** B: a carry-back that took last year's full rate taxable income from $100,000 to $50,000 takes 0.72 × $50,000. */
    @Test
    void aCarryBackTakesWhatItsYearAdded() {
        var lines = GripModel.schedule53(operating(GripModel.Facts.builder()
                .priorYears(List.of(GripModel.PriorYear.builder()
                        .taxableIncomeBefore(amount("200000"))
                        .smallBusinessIncomeBefore(amount("100000"))
                        .aggregateInvestmentIncomeBefore(BigDecimal.ZERO)
                        .taxableIncomeAfter(amount("150000"))
                        .smallBusinessIncomeAfter(amount("100000"))
                        .aggregateInvestmentIncomeAfter(BigDecimal.ZERO)
                        .build()))));

        assertThat(cents(lines.futureTaxConsequences())).isEqualByComparingTo("36000.00");
        assertThat(cents(lines.grip())).isEqualByComparingTo("82200.00");
    }

    /**
     * B nets the years (s. 89(1) "general rate income pool", I − J over the three years): a carry-back taking $10,000
     * off the first year's full rate taxable income and a net capital loss carried back to the second adding $4,000 to
     * its own (its investment and small business income falling by more than its taxable income) give lines 500
     * $7,200 and 520 −$2,880, and 560 $4,320, where the form's per-year floor would give $7,200.
     */
    @Test
    void theYearsBeforeAreNetted() {
        var lines = GripModel.schedule53(operating(GripModel.Facts.builder()
                .priorYears(List.of(
                        GripModel.PriorYear.builder()
                                .taxableIncomeBefore(amount("200000"))
                                .smallBusinessIncomeBefore(amount("100000"))
                                .aggregateInvestmentIncomeBefore(BigDecimal.ZERO)
                                .taxableIncomeAfter(amount("190000"))
                                .smallBusinessIncomeAfter(amount("100000"))
                                .aggregateInvestmentIncomeAfter(BigDecimal.ZERO)
                                .build(),
                        GripModel.PriorYear.builder()
                                .taxableIncomeBefore(amount("200000"))
                                .smallBusinessIncomeBefore(amount("100000"))
                                .aggregateInvestmentIncomeBefore(amount("50000"))
                                .taxableIncomeAfter(amount("196000"))
                                .smallBusinessIncomeAfter(amount("96000"))
                                .aggregateInvestmentIncomeAfter(amount("46000"))
                                .build()))));

        assertThat(cents(lines.firstPreviousYear())).isEqualByComparingTo("7200.00");
        assertThat(cents(lines.secondPreviousYear())).isEqualByComparingTo("-2880.00");
        assertThat(cents(lines.thirdPreviousYear())).isEqualByComparingTo("0.00");
        assertThat(cents(lines.futureTaxConsequences())).isEqualByComparingTo("4320.00");
    }

    /**
     * The account at the cent, half up (A12): a gain of $10,000.01 adds $5,000.005, written $5,000.01, so a capital
     * dividend of $5,000.01 is within it and bears no Part III; one of $5,000.02 exceeds it by $0.01, 3/5 of which,
     * $0.006, is $0.01 at the cent (s. 184(2), T2054 lines 2A and 375).
     */
    @Test
    void theAccountIsWrittenAtTheCent() {
        for (var paid : List.of("5000.01", "5000.02")) {
            var lines = CapitalDividendAccountModel.of(CapitalDividendAccountModel.Case.builder()
                    .events(List.of(
                            CapitalDividendAccountModel.Disposition.builder()
                                    .date(LocalDate.parse("2026-03-01"))
                                    .gain(amount("10000.01"))
                                    .taxablePart(amount("5000.005"))
                                    .build(),
                            CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                    .date(LocalDate.parse("2026-06-01"))
                                    .amount(amount(paid))
                                    .build()))
                    .build());

            assertThat(lines.accountsBefore()).isEqualByComparingTo("5000.01");
            assertThat(lines.partIIITax()).isEqualByComparingTo(paid.equals("5000.01") ? "0" : "0.01");
        }
    }

    private static CapitalDividendAccountModel.Case year(boolean separate) {
        return CapitalDividendAccountModel.Case.builder()
                .opening(CapitalDividendAccountModel.Components.NONE.toBuilder()
                        .netGains(amount("20000"))
                        .capitalDividendsPaid(amount("5000"))
                        .build())
                .events(List.of(
                        CapitalDividendAccountModel.CapitalDividendReceived.builder()
                                .date(LocalDate.parse("2026-12-01"))
                                .amount(amount("5000"))
                                .build(),
                        CapitalDividendAccountModel.Disposition.builder()
                                .date(LocalDate.parse("2026-03-01"))
                                .gain(amount("40000"))
                                .taxablePart(amount("20000"))
                                .build(),
                        CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .amount(amount("50000"))
                                .separateDividend(separate)
                                .build(),
                        CapitalDividendAccountModel.Disposition.builder()
                                .date(LocalDate.parse("2026-08-01"))
                                .gain(amount("-30000"))
                                .taxablePart(amount("-15000"))
                                .build(),
                        CapitalDividendAccountModel.InsuranceProceeds.builder()
                                .date(LocalDate.parse("2026-10-01"))
                                .proceeds(amount("100000"))
                                .adjustedCostBasis(amount("20000"))
                                .build()))
                .build();
    }

    /**
     * $15,000 open, $20,000 of a gain's untaxed half by June: $15,000 of the $50,000 dividend is over the account, 3/5
     * of it Part III. August's loss takes $15,000 the account no longer has, so it sits below nil until October's
     * $80,000 of net insurance proceeds, and December's $5,000 capital dividend received: $70,000.
     */
    @Test
    void aCapitalDividendOverTheAccountBearsPartIII() {
        var lines = CapitalDividendAccountModel.of(year(false));

        assertThat(lines.excess()).singleElement().satisfies(e -> assertThat(e).isEqualByComparingTo("15000"));
        assertThat(cents(lines.partIIITax())).isEqualByComparingTo("9000.00");
        assertThat(cents(lines.capitalDividends())).isEqualByComparingTo("35000.00");
        assertThat(cents(lines.balance())).isEqualByComparingTo("70000.00");
        assertThat(lines.closing().netGains()).isEqualByComparingTo("25000");
        assertThat(lines.closing().capitalDividendsPaid()).isEqualByComparingTo("40000");
    }

    /** s. 184(3)(c): elected, the $15,000 is a separate taxable dividend and bears no Part III. */
    @Test
    void theElectionMakesTheExcessTaxable() {
        var lines = CapitalDividendAccountModel.of(year(true));

        assertThat(lines.partIIITax()).isEqualByComparingTo("0");
        assertThat(cents(lines.separateTaxableDividends())).isEqualByComparingTo("15000.00");
        assertThat(cents(lines.balance())).isEqualByComparingTo("70000.00");
    }

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    private static BigDecimal cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
