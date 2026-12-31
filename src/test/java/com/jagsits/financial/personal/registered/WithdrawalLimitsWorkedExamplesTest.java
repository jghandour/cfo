package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.registered.WithdrawalLimitsTestUtils.born;
import static com.jagsits.financial.personal.registered.WithdrawalLimitsTestUtils.lif;
import static com.jagsits.financial.personal.registered.WithdrawalLimitsTestUtils.limits;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Rate;
import java.math.RoundingMode;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The withdrawal limits at whole cases worked by hand from the law before the engine ran, each with its working: a
 * LIF's maximum where its first year, money from another fund, the year of 90 or the RRIF minimum meet it (the federal
 * Pension Benefits Standards Regulations, 1985 ss. 20.1, 20.3; Ontario's Reg. 909, Schedule 1.1), and the one-time
 * unlock where the fund's kind, its year of establishment or a family law transfer decide it. The year is 2026: the
 * November 2025 long-term yield is 3.49%, so Ontario's rate is its 6% floor and the federal 3.49% for 15 years, then 6%.
 * A minimum is written at the cent above, a maximum at the cent below (docs/model/withdrawal-limits.md, Rounding).
 */
class WithdrawalLimitsWorkedExamplesTest implements WithAssertions {

    private static final LockedInJurisdiction ON = LockedInJurisdiction.ON;
    private static final LockedInJurisdiction FED = LockedInJurisdiction.FED;
    private static final String LIF = "LIFE_INCOME_FUND";
    private static final String RESTRICTED = "RESTRICTED_LIFE_INCOME_FUND";

    /**
     * A federal LIF set up in March 2026 with $100,000, $30,000 of it from another of the holder's LIFs earlier that
     * year; the holder 60 on January 1, 61 on December 31. PBSR s. 20.1(1)(d): C/F, F over the 30 payments to the year
     * of 90, 15 at 3.49% and the rest at 6%: 1/F = 5.5304407%. (f): "deemed to be zero in respect of that part" held in
     * another LIF of the holder earlier in the year: on the other $70,000, $3,871.308. (e): March to December, 10
     * months: × 10 ÷ 12 = $3,226.09. No minimum in the year the fund is set up (ITA s. 146.3(1) "minimum amount"). 1/F
     * was worked again from the yield after the engine ran (it was first worked on OSFI's 5.5304%).
     */
    @Test
    void aFederalFundsFirstYearEarnsOnlyOnWhatWasNotInAnotherLif() {
        var response = limits(lif(FED, 61, "100000")
                .fund(LIF)
                .firstYear(true)
                .firstYearMonths(10)
                .fromAnotherLifAtSetUp(money("30000")));

        assertThat(response.maximum().amount()).isEqualTo(money("3226.09"));
        assertThat(response.findMaximumWithdrawal()).contains(money("3226.09"));
        assertThat(response.minimum().amount()).isEqualTo(money("0"));
    }

    /**
     * The same fund set up with $100,000 none of which was in another LIF; $30,000 from another of the holder's LIFs
     * comes in later in the year. PBSR s. 20.1(1)(f) reads only what the fund held "at the time the life income fund
     * was established", so nothing is taken off: 1/F = 5.5304407% on the $100,000, $5,530.441, × 10 ÷ 12 = $4,608.70
     * (s. 20.1(1)(e)). Ontario's s. 6(3) would make the year's maximum nil. No minimum in the first year. 1/F was worked
     * again from the yield after the engine ran (it was first worked on OSFI's 5.5304%).
     */
    @Test
    void federallyMoneyFromAnotherLifAfterSetUpTakesNothingOff() {
        var response = limits(
                lif(FED, 61, "100000").firstYear(true).firstYearMonths(10).fromAnotherLif(money("30000")));

        assertThat(response.maximum().amount()).isEqualTo(money("4608.70"));
        assertThat(response.findMaximumWithdrawal()).contains(money("4608.70"));
        assertThat(response.minimum().amount()).isEqualTo(money("0"));
    }

    /**
     * Alex, born January 1, 1971, set up a federal restricted life income fund on November 2, 2025 (the year he reached
     * 54) and applies on January 1, 2026, the day he reaches 55 and the 60th day after; $80,000 on January 1. PBSR s.
     * 20.3(1)(n) allows the one-time transfer only "if the restricted life income fund is established in the calendar
     * year in which the holder of the fund reaches 55 years of age or in any subsequent calendar year": 2025 isn't, so
     * share 0 and $0, though the application is within the 60 days and in the year of 55 (written for a defect: the
     * engine tested the application's year). No locked-in total: no small-balance test. Federally no earliest age: the
     * year of birth, 1971. The minimum (ITA s. 146.3(1), Reg. 7308(4)): $80,000 / (90 − 55) = $2,285.714, $2,285.72.
     * The maximum (s. 20.3(1)(d)): 36 payments to 2061, 1/F = 5.159473%, $4,127.578, $4,127.57. Both were first
     * written rounded half up and set to the rounding above after the engine ran.
     */
    @Test
    void theFederalOneTimeTransferNeedsAFundEstablishedInTheYearOfFiftyFive() {
        var response = limits(lif(FED, 55, "80000")
                .age(55)
                .fund(RESTRICTED)
                .unlocking(born("1971-01-01", "2026-01-01")
                        .transferredInDate(day("2025-11-02"))
                        .fundsInFund(money("80000"))
                        .build()));

        var unlocking = response.findUnlocking().orElseThrow();
        assertThat(unlocking.oneTimeUnlockShare()).isEqualTo(Rate.ZERO);
        assertThat(unlocking.oneTimeUnlockMaximum()).isEqualTo(money("0"));
        assertThat(unlocking.findSmallBalance()).isEmpty();
        assertThat(unlocking.earliestLifYear()).isEqualTo(Year.of(1971));
        assertThat(response.minimum().amount()).isEqualTo(money("2285.72"));
        assertThat(response.maximum().amount()).isEqualTo(money("4127.57"));
    }

    /**
     * Alex, born March 1, 1966, set up a federal restricted life income fund on December 15, 2025 with $80,000 from a
     * locked-in RRSP; it holds $80,500 on January 1, 2026 and $82,000 on January 20, when he transfers half (36 days
     * after). PBSR s. 20.3(1)(n): "50% of the funds in that fund ... within 60 days after the establishment", the funds
     * when he transfers, not the $80,000 transferred in (Ontario's base): share 0.5, $41,000 (written for a defect: the
     * engine took the $80,000). No locked-in total: no small-balance test; the earliest LIF year his year of birth,
     * 1966. The minimum (ITA s. 146.3(1), Reg. 7308(4)): $80,500 / (90 − 59) = $2,596.774, $2,596.78. The maximum (s.
     * 20.3(1)(d)): 31 payments to 2056, 1/F = 5.455191%, $4,391.428, $4,391.42.
     */
    @Test
    void theFederalOneTimeTransferIsHalfOfTheFundsInTheFundOnTheDay() {
        var response = limits(lif(FED, 60, "80500")
                .fund(RESTRICTED)
                .unlocking(born("1966-03-01", "2026-01-20")
                        .transferredInDate(day("2025-12-15"))
                        .transferredIn(money("80000"))
                        .fundsInFund(money("82000"))
                        .build()));

        var unlocking = response.findUnlocking().orElseThrow();
        assertThat(unlocking.oneTimeUnlockShare()).isEqualTo(Rate.of("0.5"));
        assertThat(unlocking.oneTimeUnlockMaximum()).isEqualTo(money("41000"));
        assertThat(unlocking.findSmallBalance()).isEmpty();
        assertThat(unlocking.earliestLifYear()).isEqualTo(Year.of(1966));
        assertThat(response.minimum().amount()).isEqualTo(money("2596.78"));
        assertThat(response.maximum().amount()).isEqualTo(money("4391.42"));
    }

    /**
     * A federal LIF set up in October 2026 with $100,000, $40,000 of it from another of the holder's LIFs earlier that
     * year; the holder 89 on January 1, 90 by December 31. PBSR s. 20.1(1)(d.1): from the year of 90 a payment "shall
     * not exceed the value of the funds held in the fund immediately before the time of the payment" (C/F with F one
     * payment). (f): zero on the $40,000, so the other 60% counts; (e): October to December, 3 months. The year's
     * figure $60,000 × 3 ÷ 12 = $15,000, and each payment's cap 60% × 3 ÷ 12 = 15% of the fund just before it, so no
     * fixed maximum for the year. No minimum in the year the fund is set up.
     */
    @Test
    void aFederalFundSetUpInTheYearOfNinetyCapsEachPaymentAtItsOwnPartsMonths() {
        var response = limits(lif(FED, 90, "100000")
                .fund(LIF)
                .firstYear(true)
                .firstYearMonths(3)
                .fromAnotherLifAtSetUp(money("40000")));

        assertThat(response.maximum().findValueShare().orElseThrow().value()).isEqualByComparingTo("0.15");
        assertThat(response.maximum().amount()).isEqualTo(money("15000"));
        assertThat(response.findMaximumWithdrawal()).isEmpty();
        assertThat(response.minimum().amount()).isEqualTo(money("0"));
    }

    /**
     * A LIF of the default jurisdiction, Ontario's, $100,000 on January 1, the owner 65 then and 66 on December 31,
     * $3,000 earned last year. Reg. 909 Sch. 1.1 s. 6(1) para. 3: C/F, F the value of $1 a year to the year of 90, 25
     * payments, at 6% (s. 6(2)): F = 13.55036, $100,000 ÷ F = $7,379.879, $7,379.87 at the cent below (set there after
     * the engine ran, from $7,379.88 half up), more than last year's $3,000 (para. 1), so not from the earnings.
     */
    @Test
    void ontariosMaximumByDefaultIsTheAnnuityAtSixPercent() {
        var response = limits(WithdrawalLimitsRequest.Lif.builder()
                .year(Year.of(2026))
                .age(65)
                .ageAtYearEnd(66)
                .balance(money("100000"))
                .lastYearEarnings(money("3000")));

        assertThat(response.maximum().amount()).isEqualTo(money("7379.87"));
        assertThat(response.maximum().fromEarnings()).isFalse();
    }

    /**
     * An Ontario LIF set up in March 2026 with $100,000, $30,000 of it from another LIF the owner held earlier that
     * year; the owner 60 on January 1. Reg. 909 Sch. 1.1 s. 6(3): "if any money in the fund is derived from money
     * transferred ... from another life income fund ..., the maximum amount that may be paid out of the fund in the
     * fiscal year in which the money is transferred into the fund is zero": the whole fund's, $0 (otherwise 10/12 of
     * $6,853.67, $5,711.39). No minimum in the year the fund is set up, so nothing is paid over it.
     */
    @Test
    void ontariosMaximumIsNilInAFirstYearOfMoneyFromAnotherLif() {
        var response =
                limits(lif(ON, 61, "100000").firstYear(true).firstYearMonths(10).fromAnotherLif(money("30000")));

        assertThat(response.maximum().amount()).isEqualTo(money("0"));
        assertThat(response.maximum().minimumPaid()).isFalse();
        assertThat(response.minimum().amount()).isEqualTo(money("0"));
        assertThat(response.findMaximumWithdrawal()).contains(money("0"));
    }

    /**
     * An Ontario LIF in a year after its first, $100,000 on January 1, the owner 65 then, $30,000 taken in this year
     * from another LIF. The minimum: the RRIF's factor at 65, 1 ÷ (90 − 65) = 4% (Reg. 7308(4); a LIF isn't a
     * qualifying fund): $4,000. The maximum: nil for the year (Reg. 909 Sch. 1.1 s. 6(3)), its rate still the age's,
     * 7.37988%. s. 6(6): "If the minimum amount ... is greater than the maximum amount ..., the minimum amount must be
     * paid out of the fund", so the $4,000 minimum is what may be paid.
     */
    @Test
    void ontariosMinimumIsPaidWhereMoneyFromAnotherLifMakesTheMaximumNil() {
        var response = limits(lif(ON, 66, "100000").fromAnotherLif(money("30000")));

        assertThat(response.minimum().amount()).isEqualTo(money("4000"));
        assertThat(response.maximum().amount()).isEqualTo(money("0"));
        assertThat(response.maximum().rate().value().setScale(7, RoundingMode.HALF_UP))
                .isEqualByComparingTo("0.0737988");
        assertThat(response.maximum().minimumPaid()).isTrue();
        assertThat(response.findMaximumWithdrawal()).contains(money("4000"));
    }

    /**
     * Sam's Ontario LIF set up on March 1, 2026 with $100,000, $30,000 of it from another LIF transferred under a family
     * arbitration award; Sam applies on March 20, within the 60 days (Reg. 909 Sch. 1.1 s. 8(4)). s. 8(2.1): "up to 50
     * per cent of the total market value of the assets transferred into the fund"; s. 8(3) denies assets from a life
     * income fund "unless the transfer ... was made in accordance with the terms of an order under the Family Law Act,
     * a family arbitration award or a domestic contract": this one was, so nothing is left out: share 0.5 of $100,000,
     * $50,000. The year's maximum is nil (s. 6(3), money from another LIF in the year).
     */
    @Test
    void ontariosOneTimeUnlockCountsAnotherLifsMoneyMovedUnderFamilyLaw() {
        var response = limits(lif(ON, 61, "100000")
                .firstYear(true)
                .firstYearMonths(10)
                .fromAnotherLif(money("30000"))
                .unlocking(born("1965-06-01", "2026-03-20")
                        .transferredInDate(day("2026-03-01"))
                        .transferredIn(money("100000"))
                        .transferredInFromAnotherLif(true)
                        .fromAnotherLifUnderFamilyLaw(true)
                        .build()));

        var unlocking = response.findUnlocking().orElseThrow();
        assertThat(unlocking.oneTimeUnlockShare()).isEqualTo(Rate.of("0.5"));
        assertThat(unlocking.oneTimeUnlockMaximum()).isEqualTo(money("50000"));
        assertThat(response.maximum().amount()).isEqualTo(money("0"));
    }
}
