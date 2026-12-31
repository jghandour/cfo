package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.tax.PayoutWithinIncome.Rational;
import java.math.BigInteger;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The cent left at the one share of the payouts (PayoutWithinIncome's remainder), on a dividend other than eligible. */
class PayoutWithinIncomeRemainderTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    /**
     * $2,000 of dividends other than eligible less $1,000.01 of carrying charges (s. 20(1)(c)), $1,000 paid to each of
     * Alex and Sam: past the income, so each slip has the part of its payout that is of the income (s. 104(6)(b) A).
     * With $p paid to each the trust keeps $2,000 − 2p of dividends, grossed up 15% (s. 82(1)(b)), so the income left
     * is $2,300 − 2.3p written to the cent, less $1,000.01: not below nil up to $565.21 each, a cent left ($869.58
     * kept is $1,000.02 grossed up). The cent goes onto the first slip, the fractions dropped and the payouts equal:
     * $565.22 and $565.21, $869.57 kept, $1,000.01 grossed up, the income left nil; a cent on the second too would
     * leave $869.56, $999.99 grossed up, two cents short. Worked by hand before the engine ran.
     */
    @Test
    void theCentLeftGoesOntoADividendOtherThanEligible() {
        var allocation = EstateAllocation.builder().nonEligibleDividends(Money.of(1_000));
        var income = EstateIncome.builder()
                .province(Province.ON)
                .nonEligibleDividends(Money.of(2_000))
                .carryingCharges(Money.of("1000.01"))
                .allocations(List.of(
                        allocation.name("Alex").build(), allocation.name("Sam").build()))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.slips().get(0).nonEligibleDividends()).isEqualTo(Money.of("565.22"));
        assertThat(tax.slips().get(1).nonEligibleDividends()).isEqualTo(Money.of("565.21"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("1130.43"));
        assertThat(tax.dividendGrossUp()).isEqualTo(Money.of("130.44"));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
    }

    /** A slip's box written at the cent: half a cent away from nil, less than half toward it. */
    @Test
    void anExactAmountIsWrittenToTheNearestCentAHalfAwayFromNil() {
        assertThat(rational(1, 200).roundHalfUpCents()).isEqualTo(Money.of("0.01"));
        assertThat(rational(1, 250).roundHalfUpCents()).isEqualTo(Money.ZERO);
        assertThat(rational(3, 200).roundHalfUpCents()).isEqualTo(Money.of("0.02"));
        assertThat(rational(-1, 200).roundHalfUpCents()).isEqualTo(Money.of("-0.01"));
        assertThat(rational(-1, 250).roundHalfUpCents()).isEqualTo(Money.ZERO);
    }

    @Test
    void anExactAmountIsNeitherMoreNorLessThanItsEqualAndNilIsNotPositive() {
        assertThat(rational(1, 2).isLessThan(rational(2, 4))).isFalse();
        assertThat(rational(1, 2).isGreaterThan(rational(2, 4))).isFalse();
        assertThat(Rational.ZERO.isPositive()).isFalse();
    }

    private static Rational rational(long p, long q) {
        return Rational.of(BigInteger.valueOf(p), BigInteger.valueOf(q));
    }
}
