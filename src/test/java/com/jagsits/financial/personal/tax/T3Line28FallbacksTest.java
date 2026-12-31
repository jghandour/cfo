package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Line 28 by {@link T3Policy.AmountsDesignated#MOST_THE_LOSSES_CAN_USE} where the designation its losses would take
 * whole is invalid (T3Line28's mostTheLossesCanUse): each case a graduated rate estate in Ontario in 2026 that pays
 * out all its income, worked by hand before the engine ran from s. 104(13.1) and (13.2) (each beneficiary's part A/B
 * of the designation), (13.3) (void where taxable income is above nil), s. 104(19) and s. 82(1)(b) (a dividend no
 * longer designated is the trust's, grossed up 38%), s. 104(21) and (21.3) (the gains designated at most the net
 * taxable capital gains, what line 35 leaves of the trust's taxable capital gains) and s. 111(1).
 */
class T3Line28FallbacksTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final InflationIndex PRICES = InflationIndex.of(YEAR, Rate.ZERO);

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    /**
     * Several beneficiaries, a dividend's gross-up past the losses: $1,000 of interest paid to Alex, $1,000 of eligible
     * dividends paid to Sam, $600 of non-capital losses. $600 designated under s. 104(13.1) is $300 of each
     * beneficiary's income (A/B a half), so $300 of the dividends are the trust's again, grossed up $114: net income
     * $714, $114 past the losses, the designation void (s. 104(13.3)). A designation of D brings back D / 2 of
     * dividends, so net income is D and 38% of D / 2: 1.19 D, at most $600 where D is at most $504.20. At $504.20,
     * $252.10 of dividends are the trust's, $347.90 grossed up ($95.80), net income $504.20 + $95.80 = $600.00; at
     * $504.21 the slip's dividends are written down to $747.89, $252.11 the trust's, $347.91 grossed up, net income
     * $600.01.
     */
    @Test
    void theMostUnderSection104Subsection13Point1ThatADividendsGrossUpLeavesWithinTheLosses() {
        var tax = file(withLosses(
                EstateIncome.builder()
                        .investmentIncome(Money.of(1_000))
                        .eligibleDividends(Money.of(1_000))
                        .allocations(List.of(
                                EstateAllocation.builder()
                                        .name("Alex")
                                        .otherIncome(Money.of(1_000))
                                        .build(),
                                EstateAllocation.builder()
                                        .name("Sam")
                                        .eligibleDividends(Money.of(1_000))
                                        .build())),
                Money.ZERO,
                Money.of(600)));

        assertThat(made(tax, ElectingT3Return.INCOME_DESIGNATED)).isEqualTo(Money.of("504.20"));
        assertThat(made(tax, ElectingT3Return.GAINS_DESIGNATED)).isEqualTo(Money.ZERO);
        assertThat(tax.incomeDesignated()).isEqualTo(Money.of("504.20"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("1495.80"));
        assertThat(tax.dividendGrossUp()).isEqualTo(Money.of("95.80"));
        assertThat(tax.netIncome()).isEqualTo(Money.of(600));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(600));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().get(0).otherIncome()).isEqualTo(Money.of("747.90"));
        assertThat(tax.slips().get(1).eligibleDividends()).isEqualTo(Money.of("747.90"));
    }

    /**
     * Line 35 taking every net taxable capital gain, beside a s. 104(13.1) part: $2,000 of capital gains ($1,000
     * taxable) and $500 of interest, all paid to Alex, $1,000 of net capital losses and $300 of non-capital losses.
     * The losses would take $1,000 under s. 104(13.2) and $300 under s. 104(13.1), but line 35 at $1,000 leaves no net
     * taxable capital gains (s. 104(21.3)), so no s. 104(21) designation for s. 104(13.2)'s part to be a share of; so
     * with the $1,000 alone. The $300 alone holds: it comes off the gains first, $300 of taxable gains kept and line
     * 35 $300. Beside it, $D under s. 104(13.2) keeps $300 + D of taxable gains for line 35 and leaves $700 − D of net
     * taxable capital gains: the most is $699.99, a cent of them left. Line 35 takes the $999.99 of net income, line
     * 34 nothing; the slip has the $500 of interest and, s. 104(13.2)(b) taking the $699.99 off the cent s. 104(21)
     * designates, the cent of taxable gains left as other income.
     */
    @Test
    void theMostUnderSection104Subsection13Point2BesideThePartUnderSubsection13Point1() {
        var tax = file(withLosses(
                EstateIncome.builder()
                        .capitalGains(Money.of(2_000))
                        .investmentIncome(Money.of(500))
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(2_000))
                                .otherIncome(Money.of(500))
                                .build())),
                Money.of(1_000),
                Money.of(300)));

        assertThat(made(tax, ElectingT3Return.INCOME_DESIGNATED)).isEqualTo(Money.of(300));
        assertThat(made(tax, ElectingT3Return.GAINS_DESIGNATED)).isEqualTo(Money.of("699.99"));
        assertThat(tax.incomeDesignated()).isEqualTo(Money.of("999.99"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("500.01"));
        assertThat(tax.netIncome()).isEqualTo(Money.of("999.99"));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("999.99"));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().capitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of("500.01"));
    }

    /**
     * Line 35 taking every net taxable capital gain, no s. 104(13.1) part: $2,000 of capital gains ($1,000 taxable)
     * paid to Alex and $1,000 of net capital losses. $1,000 under s. 104(13.2) has line 35 at $1,000, no net taxable
     * capital gains left; $D has line 35 at $D and $1,000 − D left: the most is $999.99. The slip's cent of taxable
     * gains is other income, as above.
     */
    @Test
    void theMostUnderSection104Subsection13Point2ThatLeavesNetTaxableCapitalGains() {
        var tax = file(withLosses(
                EstateIncome.builder()
                        .capitalGains(Money.of(2_000))
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(2_000))
                                .build())),
                Money.of(1_000),
                Money.ZERO));

        assertThat(made(tax, ElectingT3Return.INCOME_DESIGNATED)).isEqualTo(Money.ZERO);
        assertThat(made(tax, ElectingT3Return.GAINS_DESIGNATED)).isEqualTo(Money.of("999.99"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("0.01"));
        assertThat(tax.netIncome()).isEqualTo(Money.of("999.99"));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("999.99"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().capitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of("0.01"));
    }

    /** The trust's losses of other years: the one place these cases build them. */
    private static EstateIncome.EstateIncomeBuilder withLosses(
            EstateIncome.EstateIncomeBuilder income, Money netCapitalLosses, Money nonCapitalLosses) {
        LocalDate lossYear = LocalDate.parse("2025-12-31");
        return income.netCapitalLosses(NetCapitalLosses.of(Map.of(lossYear, netCapitalLosses)))
                .nonCapitalLosses(nonCapitalLosses.isZero() ? Map.of() : Map.of(lossYear, nonCapitalLosses));
    }

    private static GraduatedRateEstateTax file(EstateIncome.EstateIncomeBuilder income) {
        return engine.graduatedRateEstate(
                YEAR,
                income.province(Province.ON)
                        .policy(T3Policy.DEFAULT.withAmountsDesignated(
                                T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE))
                        .build(),
                PRICES);
    }

    private static Money made(GraduatedRateEstateTax tax, String election) {
        return tax.elections().stream()
                .filter(e -> e.election().equals(election))
                .map(ElectionMade::amount)
                .findFirst()
                .orElseThrow();
    }
}
