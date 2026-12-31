package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The part of the payouts the trust's income reaches (s. 104(6)(b) A, s. 104(13)(a)) beside what s. 75(2) makes a
 * contributor's, which is no income of the trust's and stays whole on its slip: each worked by hand before the engine
 * ran.
 */
class PayoutWithinIncomeTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final TaxTables.Federal FEDERAL =
            PersonalTaxEngineTestUtils.federalTables().forYear(YEAR, InflationIndex.of(YEAR, Rate.ZERO));

    private static final EstateAllocation SAMS_UNDER_75_2 = EstateAllocation.builder()
            .name("Sam")
            .otherIncome(Money.of(1_000))
            .deemedIncomeOfThePerson(true)
            .build();

    /**
     * $4,000 of interest, $1,000 of it Sam's under s. 75(2), and $5,000 paid to Alex: the trust's own $3,000 reaches
     * 3/5 of Alex's payout, $3,000 exactly, Sam's $1,000 whole beside it, nothing left.
     */
    @Test
    void theTrustsPayoutIsCutBesideAContributorsWhole() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(4_000))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(5_000))
                                .build(),
                        SAMS_UNDER_75_2))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::otherIncome, EstateAllocation::deemedIncomeOfThePerson)
                .containsExactly(tuple(Money.of(3_000), false), tuple(Money.of(1_000), true));
        assertThat(lines.cut()).isTrue();
        assertThat(lines.incomeLeft()).isEqualTo(Money.ZERO);
    }

    /**
     * $1,000 of interest, all of it Sam's under s. 75(2), and $500 paid to Alex: the trust has no income of its own, so
     * none of Alex's payout is income (s. 104(6)(b) A nil), a payment of capital.
     */
    @Test
    void noneOfThePayoutIsIncomeWhereTheContributorsIsAll() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(1_000))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(500))
                                .build(),
                        SAMS_UNDER_75_2))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::otherIncome)
                .containsExactly(Money.ZERO, Money.of(1_000));
        assertThat(lines.cut()).isTrue();
        assertThat(lines.incomeLeft()).isEqualTo(Money.ZERO);
    }

    /**
     * $3,000 of interest, $1,000 of it Sam's under s. 75(2), and $100 of foreign income the trust keeps, $150 of foreign
     * tax on it (past the income, the search's halving): 15% of the $100, $15, is creditable and s. 20(11) deducts the
     * other $135, so the income before s. 104(6) is $3,100 - $135 = $2,965, $1,965 of it the trust's own. Alex's $4,000
     * payout is cut to that $1,965, Sam's $1,000 whole.
     */
    @Test
    void thePayoutIsCutWhereTheForeignTaxPassesTheForeignIncome() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(3_000))
                .foreignIncome(Money.of(100))
                .foreignTaxPaid(Money.of(150))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(4_000))
                                .build(),
                        SAMS_UNDER_75_2))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.foreignTaxDeduction()).isEqualTo(Money.of(135));
        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::otherIncome)
                .containsExactly(Money.of(1_965), Money.of(1_000));
        assertThat(lines.incomeLeft()).isEqualTo(Money.ZERO);
    }

    /**
     * $100 of eligible dividends all paid to Alex, $49.99 of carrying charges: kept, a dividend is grossed up 38% (s.
     * 82(1)(b)), so the income left is k + 1.38 k rounded - $49.99 on k kept. $36.23 kept leaves $36.23 + $13.77 - $49.99
     * = $0.01, $36.22 kept $36.22 + $13.76 - $49.99, past it: $63.77 is paid out of the income, a cent left that no
     * part of Alex's payout can take, none of it other income.
     */
    @Test
    void aCentLeftGoesOnNoKindThePayoutHasNone() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .eligibleDividends(Money.of(100))
                .carryingCharges(Money.of("49.99"))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .eligibleDividends(Money.of(100))
                        .build()))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::eligibleDividends, EstateAllocation::otherIncome)
                .containsExactly(tuple(Money.of("63.77"), Money.ZERO));
        assertThat(lines.incomeLeft()).isEqualTo(Money.of("0.01"));
    }

    /**
     * $1,499.99 of interest, $1,000 paid to Alex and $2,000 to Sam: at the share 1/2 both reach a cent more together
     * ($500 + $1,000 = $1,500, past the income), so below it they are written $499.99 and $999.99, a cent left. Both
     * drop the same fraction at 1/2 (half a cent each of $0.01's step), so the cent goes to the larger payout, Sam's:
     * $499.99 and $1,000.00.
     */
    @Test
    void aTiedRemainderGoesToTheLargerPayout() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of("1499.99"))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(1_000))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(2_000))
                                .build()))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::otherIncome)
                .containsExactly(Money.of("499.99"), Money.of("1000.00"));
        assertThat(lines.incomeLeft()).isEqualTo(Money.ZERO);
    }

    /**
     * The same payouts, Sam's first, where $1 of foreign income kept bears $2 of foreign tax (the search's halving): 15%
     * of the $1, $0.15, is creditable and s. 20(11) deducts the other $1.85, so $1,500.84 of interest leaves the same
     * $1,499.99. Just below the share 1/2, where the halving stops, Alex's $1,000 drops more of a cent than Sam's $2,000
     * (1,000 s - $499.99 against 2,000 s - $999.99, the first the larger below 1/2), so the cent left goes to him:
     * $999.99 and $500.00.
     */
    @Test
    void theRemainderGoesToTheLargestFractionWhereTheForeignTaxPassesTheForeignIncome() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of("1500.84"))
                .foreignIncome(Money.of(1))
                .foreignTaxPaid(Money.of(2))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(2_000))
                                .build(),
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(1_000))
                                .build()))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.foreignTaxDeduction()).isEqualTo(Money.of("1.85"));
        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::otherIncome)
                .containsExactly(Money.of("999.99"), Money.of("500.00"));
        assertThat(lines.incomeLeft()).isEqualTo(Money.ZERO);
    }

    /**
     * Exact-cent part in {@code withinIncomeBisected}: $1,000,001.00 interest, $1,000,000.01 eligible dividends, $1.00
     * foreign income with $2.00 foreign tax ($1.85 s. 20(11) deduction), and $0.18 carrying charges; Alex receives
     * $1,000,000.00 other income and $1,000,000.01 eligible dividends. At share 0.99999999, both floor to $999,999.99
     * (leaving $0.02 eligible dividends with $0.01 gross-up -> $1,999,999.99 income, $0.01 left), whereas at
     * 0.9999999900000001 eligible dividends step to $1,000,000.00 (dropping the $0.01 gross-up -> -$0.01 left). Even
     * though {@code otherIncome}'s dropped fraction at the converged share is zero, {@code partsDecimal} includes it so
     * it takes the remaining cent.
     */
    @Test
    void anExactCentPartStillReceivesARemainingCentWhenForeignTaxPassesForeignIncome() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of("1000001.00"))
                .eligibleDividends(Money.of("1000000.01"))
                .foreignIncome(Money.of(1))
                .foreignTaxPaid(Money.of(2))
                .carryingCharges(Money.of("0.18"))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .otherIncome(Money.of("1000000.00"))
                        .eligibleDividends(Money.of("1000000.01"))
                        .build()))
                .build();

        var lines = PayoutWithinIncome.withinIncome(FEDERAL, YEAR, income);

        assertThat(lines.foreignTaxDeduction()).isEqualTo(Money.of("1.85"));
        assertThat(lines.income().allocations())
                .extracting(EstateAllocation::otherIncome, EstateAllocation::eligibleDividends)
                .containsExactly(tuple(Money.of("1000000.00"), Money.of("999999.99")));
        assertThat(lines.incomeLeft()).isEqualTo(Money.ZERO);
    }
}
