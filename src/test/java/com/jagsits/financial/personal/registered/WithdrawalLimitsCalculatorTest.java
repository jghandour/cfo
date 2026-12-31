package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.personal.registered.WithdrawalLimitsTestUtils.born;
import static com.jagsits.financial.personal.registered.WithdrawalLimitsTestUtils.lif;
import static com.jagsits.financial.personal.registered.WithdrawalLimitsTestUtils.limits;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.payroll.ContributionTablesTestUtils;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.LifLimits;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.Minimum;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.RrifLimits;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.Unlocking;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A RRIF's minimum, a LIF's maximum and the ways out of a locked-in account, each case worked from the law before the
 * engine ran (ITA s. 146.3(1) "minimum amount" and Income Tax Regulations s. 7308; the federal Pension Benefits
 * Standards Regulations, 1985 ss. 20.1, 20.3; Ontario's pension regulation, Schedules 1.1 and 3), without Spring
 * ({@link WithdrawalLimitsTestUtils}). The year is 2026: the November 2025 long-term yield is 3.49%, so Ontario's rate is
 * its 6% floor throughout and the federal 3.49% for 15 years, then 6%; the YMPE is $74,600.
 */
class WithdrawalLimitsCalculatorTest implements WithAssertions {

    private static final LockedInJurisdiction ON = LockedInJurisdiction.ON;
    private static final LockedInJurisdiction FED = LockedInJurisdiction.FED;
    private static final String LIF = "LIFE_INCOME_FUND";
    private static final String RESTRICTED = "RESTRICTED_LIFE_INCOME_FUND";

    private static WithdrawalLimitsRequest.Rrif.RrifBuilder<?, ?> rrif(int age, String balance) {
        return WithdrawalLimitsRequest.Rrif.builder()
                .year(Year.of(2026))
                .age(age)
                .balance(Money.of(balance));
    }

    private static Minimum minimum(WithdrawalLimitsRequest.WithdrawalLimitsRequestBuilder<?, ?> request) {
        return WithdrawalLimitsTestUtils.calculate(request.build()).minimum();
    }

    private static Money maximum(WithdrawalLimitsRequest.Lif.LifBuilder<?, ?> request) {
        return limits(request).maximum().amount();
    }

    private static Set<ValidationError> refusals(WithdrawalLimitsRequest.WithdrawalLimitsRequestBuilder<?, ?> request) {
        try {
            WithdrawalLimitsTestUtils.calculate(request.build());
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError refused(String field, String message) {
        return ValidationError.of(field, message);
    }

    /**
     * C/F to the cent below, F the value at the beginning of the year of $1 paid at the beginning of each of
     * {@code payments} years: a payment k years out is discounted at {@code first} for its first 15 years and at
     * {@code later} for the rest.
     */
    private static Money byFormula(String balance, int payments, String first, String later) {
        var mc = MathContext.DECIMAL128;
        var f = BigDecimal.ZERO;
        for (int k = 0; k < payments; k++) {
            var discount = BigDecimal.ONE
                    .add(new BigDecimal(first))
                    .pow(Math.min(k, 15), mc)
                    .multiply(BigDecimal.ONE.add(new BigDecimal(later)).pow(Math.max(0, k - 15), mc), mc);
            f = f.add(BigDecimal.ONE.divide(discount, mc), mc);
        }
        return Money.of(new BigDecimal(balance).divide(f, mc).setScale(2, RoundingMode.FLOOR));
    }

    /**
     * ITA s. 146.3(1) "minimum amount": the January 1 value times the prescribed factor, 1/(90 − Y) for an age Y under
     * 71 (Regulations s. 7308(4)). $100,000 at 65: a twenty-fifth, $4,000; at 70, a twentieth. Written at the cent
     * above, so that paying it meets the minimum; a RRIF has no maximum.
     */
    @Test
    void aRrifsMinimumUnderSeventyOneIsTheBalanceOverNinetyLessTheAge() {
        var response = (RrifLimits)
                WithdrawalLimitsTestUtils.calculate(rrif(65, "100000").build());

        assertThat(response.minimum().amount()).isEqualTo(Money.of(4_000));
        assertThat(response.minimum().rate()).isEqualTo(Rate.of("0.04"));
        assertThat(response.minimumAge()).isEqualTo(65);
        assertThat(response.year()).isEqualTo(Year.of(2026));
        assertThat(response.engine().version()).isEqualTo("test");
        assertThat(response.engine().tablesUsed().read()).isNotEmpty();
        assertThat(response.findMaximumWithdrawal()).isEmpty();
        assertThat(response.findMaximumValueShare()).isEmpty();
        assertThat(response.warnings()).isEmpty();
        assertThat(minimum(rrif(70, "100000")).amount()).isEqualTo(Money.of(5_000));
        assertThat(minimum(rrif(65, "100000.01")).amount()).isEqualTo(Money.of("4000.01"));
        assertThat(minimum(rrif(0, "90")).amount()).isEqualTo(Money.of(1));
    }

    /**
     * Regulations s. 7308(4)'s table from 71: 0.0528 at 71, 0.0540 at 72, 0.1879 at 94 and 0.2 at 95 and every age
     * after. A fraction of a cent is a cent more: $100.01 at 71 is $5.280528, $5.29.
     */
    @Test
    void fromSeventyOneTheMinimumIsTheTablesFactor() {
        assertThat(minimum(rrif(71, "100000")).amount()).isEqualTo(Money.of(5_280));
        assertThat(minimum(rrif(71, "100000")).rate()).isEqualTo(Rate.of("0.0528"));
        assertThat(minimum(rrif(72, "100000")).amount()).isEqualTo(Money.of(5_400));
        assertThat(minimum(rrif(94, "100000")).amount()).isEqualTo(Money.of(18_790));
        assertThat(minimum(rrif(95, "100000")).amount()).isEqualTo(Money.of(20_000));
        assertThat(minimum(rrif(110, "100000")).amount()).isEqualTo(Money.of(20_000));
        assertThat(minimum(rrif(110, "100000")).rate()).isEqualTo(Rate.of("0.2"));
        assertThat(minimum(rrif(71, "100.01")).amount()).isEqualTo(Money.of("5.29"));
    }

    /**
     * A qualifying retirement income fund (Regulations s. 7308(2)) reads s. 7308(3)'s table, which differs at 71 alone:
     * 1/(90 − X) there too, a nineteenth, $5,263.157..., $5,263.16; the same 0.0540 at 72 and a twentieth at 70.
     */
    @Test
    void aQualifyingFundsFactorAtSeventyOneIsANineteenth() {
        var qualifying = minimum(rrif(71, "100000").qualifyingFund(true));

        assertThat(qualifying.amount()).isEqualTo(Money.of("5263.16"));
        assertThat(qualifying.rate().value().setScale(10, RoundingMode.HALF_UP)).isEqualByComparingTo("0.0526315789");
        assertThat(minimum(rrif(72, "100000").qualifyingFund(true)).amount()).isEqualTo(Money.of(5_400));
        assertThat(minimum(rrif(70, "100000").qualifyingFund(true)).amount()).isEqualTo(Money.of(5_000));
    }

    /**
     * s. 146.3(1) "minimum amount" reads the spouse's age where the annuitant so elected before any payment: a
     * 75-year-old's fund on a 65-year-old spouse's age pays a twenty-fifth. And nothing in the year the fund is entered
     * into: the minimum is of the value at the beginning of the year, when there was no fund.
     */
    @Test
    void theSpousesAgeWhereElectedAndNoMinimumInTheFirstYear() {
        var elected = WithdrawalLimitsTestUtils.calculate(
                rrif(75, "100000").spouseAge(65).build());
        assertThat(elected.minimumAge()).isEqualTo(65);
        assertThat(elected.minimum().amount()).isEqualTo(Money.of(4_000));
        assertThat(minimum(rrif(75, "100000")).amount()).isEqualTo(Money.of(5_820));

        var first = WithdrawalLimitsTestUtils.calculate(
                rrif(75, "100000").firstYear(true).build());
        assertThat(first.minimum()).isEqualTo(Minimum.NIL);
        assertThat(first.minimum().amount()).isEqualTo(Money.ZERO);
        assertThat(first.minimum().rate()).isEqualTo(Rate.ZERO);
        assertThat(first.engine().tablesUsed().read()).isEmpty();
    }

    /**
     * An empty year is the clock's (2026). The factors are those of 2015 and later years, so an earlier year is
     * refused; and "the minimum amount under a retirement income fund for 2020 is 75%" of what it would be (ITA s.
     * 146.3(1.4)): $3,000 of the $4,000 at 65, $3,960 of $5,280 at 71, still written at the cent above.
     */
    @Test
    void theYearsTheFactorsAreForAndTwentyTwentysThreeQuarters() {
        var response = WithdrawalLimitsTestUtils.calculate(WithdrawalLimitsRequest.Rrif.builder()
                .age(65)
                .balance(Money.of(100_000))
                .build());
        assertThat(response.year()).isEqualTo(Year.of(2026));

        assertThat(minimum(rrif(65, "100000").year(Year.of(2015))).amount()).isEqualTo(Money.of(4_000));
        assertThat(refusals(rrif(65, "100000").year(Year.of(2014))))
                .containsExactly(refused("year", "must be 2015 or later: no earlier year's factors are stored"));
        assertThat(new FromFirstFactorsYear.Validator(WithdrawalLimitsTestUtils.CONFIGURED_MINIMUMS)
                        .isValid(null, null))
                .isTrue();

        var reduced = minimum(rrif(65, "100000").year(Year.of(2020)));
        assertThat(reduced.amount()).isEqualTo(Money.of(3_000));
        assertThat(reduced.rate()).isEqualTo(Rate.of("0.04"));
        assertThat(minimum(rrif(71, "100000").year(Year.of(2020))).amount()).isEqualTo(Money.of(3_960));
        assertThat(minimum(rrif(65, "100000.01").year(Year.of(2020))).amount()).isEqualTo(Money.of("3000.01"));
        assertThat(minimum(rrif(65, "100000").year(Year.of(2019))).amount()).isEqualTo(Money.of(4_000));
        assertThat(minimum(rrif(65, "100000").year(Year.of(2021))).amount()).isEqualTo(Money.of(4_000));
    }

    /**
     * Ontario's Schedule 1.1 s. 6(1) para. 3: C/F, F the value of $1 at the beginning of each year to the end of the
     * year the owner reaches 90, at 6% (s. 6(2): the greater of 6% and November's 3.49%). In the year of 89 there are
     * two payments, F = 1 + 1/1.06 = 2.06/1.06: $20,600 gives $10,600 exactly. In the year of 88, three: $31,836 ×
     * 1.1236/3.1836 = $11,236. In the year of 90 and after, one: the whole balance. Written at the cent below.
     */
    @Test
    void ontariosMaximumIsTheBalanceOverTheAnnuityAtSixPercent() {
        var response = limits(lif(ON, 89, "20600"));

        assertThat(response.maximum().amount()).isEqualTo(Money.of(10_600));
        assertThat(response.maximum().rate().value().setScale(10, RoundingMode.HALF_UP))
                .isEqualByComparingTo("0.5145631068");
        assertThat(response.maximum().fromEarnings()).isFalse();
        assertThat(response.maximum().minimumPaid()).isFalse();
        assertThat(response.maximum().findValueShare()).isEmpty();
        assertThat(response.findMaximumWithdrawal()).contains(Money.of(10_600));
        assertThat(response.findMaximumValueShare()).isEmpty();
        assertThat(response.findUnlocking()).isEmpty();
        // The minimum is the RRIF's, on the age on January 1 (88): 10.21%.
        assertThat(response.minimum().amount()).isEqualTo(Money.of("2103.26"));
        assertThat(response.minimumAge()).isEqualTo(88);
        assertThat(response.warnings()).isEmpty();

        assertThat(maximum(lif(ON, 88, "31836"))).isEqualTo(Money.of(11_236));
        assertThat(maximum(lif(ON, 89, "100000"))).isEqualTo(Money.of("51456.31"));
        assertThat(maximum(lif(ON, 90, "100000"))).isEqualTo(Money.of(100_000));
        assertThat(limits(lif(ON, 90, "100000")).maximum().findValueShare()).isEmpty();
        assertThat(maximum(lif(ON, 95, "100000"))).isEqualTo(Money.of(100_000));
        // 26 payments from the year of 65, and 21 from the year of 70, all at 6%.
        assertThat(maximum(lif(ON, 65, "100000"))).isEqualTo(byFormula("100000", 26, "0.06", "0.06"));
        assertThat(maximum(lif(ON, 70, "100000"))).isEqualTo(byFormula("100000", 21, "0.06", "0.06"));
        // A birthday still to come in the year changes the minimum's age, not the annuity's.
        assertThat(maximum(lif(ON, 89, "20600").age(89))).isEqualTo(Money.of(10_600));
    }

    /**
     * The federal rate (PBSR s. 20.1(1)(d)) is November's yield itself, 3.49%, for the first 15 years and 6% after:
     * two payments from the year of 89 are F = 2.0349/1.0349, so $20,349 gives $10,349, where Ontario's 6% gives
     * $20,349 × 1.06/2.06 = $10,470.84. From the year of 70 there are 21 payments, the sixteenth and later discounted
     * 15 years at 3.49% and the rest at 6%. The federal law has no earnings floor.
     */
    @Test
    void theFederalMaximumUsesNovembersYieldForFifteenYears() {
        var response = limits(lif(FED, 89, "20349"));

        assertThat(response.maximum().amount()).isEqualTo(Money.of(10_349));
        assertThat(response.maximum().findValueShare()).isEmpty();
        assertThat(response.findMaximumWithdrawal()).contains(Money.of(10_349));
        assertThat(maximum(lif(ON, 89, "20349"))).isEqualTo(Money.of("10470.84"));
        assertThat(maximum(lif(FED, 70, "100000"))).isEqualTo(byFormula("100000", 21, "0.0349", "0.06"));
        assertThat(maximum(lif(FED, 74, "100000"))).isEqualTo(byFormula("100000", 17, "0.0349", "0.06"));
        assertThat(maximum(lif(FED, 75, "100000"))).isEqualTo(byFormula("100000", 16, "0.0349", "0.06"));
        assertThat(maximum(lif(FED, 76, "100000"))).isEqualTo(byFormula("100000", 15, "0.0349", "0.0349"));

        var earnings = limits(lif(FED, 89, "20349").lastYearEarnings(Money.of(15_000)));
        assertThat(earnings.maximum().amount()).isEqualTo(Money.of(10_349));
        assertThat(earnings.maximum().fromEarnings()).isFalse();
    }

    /**
     * Schedule 1.1 s. 6(1): "the greatest of" last year's investment earnings (para. 1), those with a transferring
     * fund's in the year after the fund was established from it (para. 2) and C/F (para. 3). C/F being $10,600:
     * earnings of $12,000 are the maximum; of $10,600, C/F stands; a loss changes nothing. In the year after it was
     * established, $10,000 with the transferring fund's $3,000 is $13,000; with its loss of $2,000 the fund's own
     * $11,000 stands (para. 1 is still there). None in the year the fund is set up, which had no last year.
     */
    @Test
    void ontariosMaximumIsAtLeastLastYearsEarnings() {
        var more = limits(lif(ON, 89, "20600").lastYearEarnings(Money.of(12_000)));
        assertThat(more.maximum().amount()).isEqualTo(Money.of(12_000));
        assertThat(more.maximum().fromEarnings()).isTrue();

        var same = limits(lif(ON, 89, "20600").lastYearEarnings(Money.of(10_600)));
        assertThat(same.maximum().amount()).isEqualTo(Money.of(10_600));
        assertThat(same.maximum().fromEarnings()).isFalse();
        assertThat(maximum(lif(ON, 89, "20600").lastYearEarnings(Money.of(-5_000))))
                .isEqualTo(Money.of(10_600));

        var after = lif(ON, 89, "20600").yearEstablished(Year.of(2025));
        assertThat(maximum(after.lastYearEarnings(Money.of(10_000)).lastYearTransferringFundEarnings(Money.of(3_000))))
                .isEqualTo(Money.of(13_000));
        assertThat(maximum(after.lastYearEarnings(Money.of(11_000)).lastYearTransferringFundEarnings(Money.of(-2_000))))
                .isEqualTo(Money.of(11_000));
        assertThat(maximum(lif(ON, 89, "20600").firstYear(true).lastYearEarnings(Money.of(12_000))))
                .isEqualTo(Money.of(10_600));
    }

    /**
     * Schedule 1.1 s. 6(3): "if any money in the fund is derived from money transferred directly or indirectly from
     * another life income fund or a locked-in retirement income fund, the maximum ... in the fiscal year in which the
     * money is transferred into the fund is zero", whenever in the year it came. The RRIF minimum is then paid (s.
     * 6(6)): $2,103.26 here. Set up with such money, the fund's first year has neither. The federal rule reads only
     * what the fund was set up with (PBSR s. 20.1(1)(f)), so money moved in later changes nothing there.
     */
    @Test
    void ontariosMaximumIsNilInAYearMoneyComesFromAnotherLif() {
        var later = limits(lif(ON, 89, "20600").fromAnotherLif(Money.CENT));
        assertThat(later.maximum().amount()).isEqualTo(Money.ZERO);
        assertThat(later.maximum().minimumPaid()).isTrue();
        assertThat(later.findMaximumWithdrawal()).contains(Money.of("2103.26"));
        assertThat(later.engine().tablesUsed().read())
                .hasSizeGreaterThan(limits(lif(ON, 89, "20600"))
                        .engine()
                        .tablesUsed()
                        .read()
                        .size());

        var setUp = limits(lif(ON, 89, "20600").firstYear(true).fromAnotherLifAtSetUp(Money.CENT));
        assertThat(setUp.maximum().amount()).isEqualTo(Money.ZERO);
        assertThat(setUp.maximum().minimumPaid()).isFalse();
        assertThat(setUp.findMaximumWithdrawal()).contains(Money.ZERO);
        // What it was set up with is of its first year alone.
        assertThat(maximum(lif(ON, 89, "20600").fromAnotherLifAtSetUp(Money.of(5_000))))
                .isEqualTo(Money.of(10_600));

        assertThat(maximum(lif(FED, 89, "20349").fromAnotherLif(Money.of(5_000))))
                .isEqualTo(Money.of(10_349));
    }

    /**
     * The first year is prorated by its months, a part month counting as one (Schedule 1.1 s. 6(4); PBSR s.
     * 20.1(1)(e)): three months of $10,600 are $2,650. Federally the part set up from another life income fund of the
     * holder earlier in the year earns nothing (s. 20.1(1)(f)): of $20,349, $10,174.50 so held leaves $5,174.50, and
     * six months of it are $2,587.25.
     */
    @Test
    void theFirstYearIsProratedByItsMonths() {
        assertThat(maximum(lif(ON, 89, "20600").firstYear(true).firstYearMonths(3)))
                .isEqualTo(Money.of(2_650));
        assertThat(maximum(lif(ON, 89, "20600").firstYear(true))).isEqualTo(Money.of(10_600));
        // The months are of the first year alone.
        assertThat(maximum(lif(ON, 89, "20600").firstYearMonths(3))).isEqualTo(Money.of(10_600));

        var federal = lif(FED, 89, "20349").fund(LIF).firstYear(true).firstYearMonths(6);
        assertThat(maximum(federal)).isEqualTo(Money.of("5174.50"));
        assertThat(maximum(federal.fromAnotherLifAtSetUp(Money.of("10174.50")))).isEqualTo(Money.of("2587.25"));
        assertThat(maximum(federal.fromAnotherLifAtSetUp(Money.of(30_000)))).isEqualTo(Money.ZERO);
        // A restricted fund's rule is the same on its own kind's money (s. 20.3(1)(g)).
        assertThat(maximum(lif(FED, 89, "20349")
                        .fund(RESTRICTED)
                        .firstYear(true)
                        .firstYearMonths(6)
                        .fromAnotherLifAtSetUp(Money.of("10174.50"))))
                .isEqualTo(Money.of("2587.25"));
    }

    /**
     * PBSR s. 20.1(1)(d.1): from the year the holder reaches 90, a payment "shall not exceed the value of the funds
     * held in the fund immediately before the time of the payment": a share of what the fund then holds, not an amount
     * of the year, so the response gives the share and no maximum withdrawal. The whole fund; in the first year, the
     * months' share of the part not from another fund (s. 20.1(1)(e), (f)): six months of half are a quarter, and of
     * an empty fund the months alone. Ontario's formula in the year of 90 is one payment, the January 1 balance.
     */
    @Test
    void federallyFromNinetyEachPaymentIsWithinWhatTheFundHolds() {
        var ninety = limits(lif(FED, 90, "100000"));
        assertThat(ninety.maximum().findValueShare()).contains(Rate.ONE);
        assertThat(ninety.findMaximumValueShare()).contains(Rate.ONE);
        assertThat(ninety.findMaximumWithdrawal()).isEmpty();
        assertThat(ninety.maximum().amount()).isEqualTo(Money.of(100_000));
        assertThat(limits(lif(FED, 93, "100000")).findMaximumValueShare()).contains(Rate.ONE);
        assertThat(limits(lif(FED, 89, "100000")).findMaximumValueShare()).isEmpty();

        var first = lif(FED, 90, "100000").fund(LIF).firstYear(true).firstYearMonths(6);
        assertThat(limits(first).findMaximumValueShare().orElseThrow().value()).isEqualByComparingTo("0.5");
        var half = limits(first.fromAnotherLifAtSetUp(Money.of(50_000)));
        assertThat(half.findMaximumValueShare().orElseThrow().value()).isEqualByComparingTo("0.25");
        assertThat(half.maximum().amount()).isEqualTo(Money.of(25_000));
        var empty = limits(lif(FED, 90, "0").fund(LIF).firstYear(true).firstYearMonths(6));
        assertThat(empty.findMaximumValueShare().orElseThrow().value()).isEqualByComparingTo("0.5");

        assertThat(limits(lif(ON, 90, "100000")).findMaximumWithdrawal()).contains(Money.of(100_000));
    }

    private static Unlocking unlocking(
            WithdrawalLimitsRequest.Lif.LifBuilder<?, ?> request,
            WithdrawalLimitsRequest.Unlocking.UnlockingBuilder facts) {
        return limits(request.unlocking(facts.build())).findUnlocking().orElseThrow();
    }

    /**
     * Schedule 1.1 s. 8(2.1), (4), (8): within 60 days after assets are transferred into the fund, up to 50% "of the
     * total market value of the assets transferred into the fund", valued on the day of the transfer, all the
     * applications for that transfer together. $80,000 transferred on March 1: $40,000; with $30,000 already taken,
     * $10,000; with more than half taken, none. The sixtieth day (April 30) is in time, the sixty-first not; with no
     * transfer stated there is none. In the year the fund is set up, the balance is what was transferred in where the
     * request leaves it out; in a later year January 1's balance isn't the transfer, so its value is asked.
     */
    @Test
    void ontariosOneTimeUnlockIsHalfOfWhatWasTransferredIn() {
        var whole = unlocking(newFund(ON, "82000"), transferredOnMarch1().transferredIn(Money.of(80_000)));
        assertThat(whole.oneTimeUnlockShare()).isEqualTo(Rate.of("0.5"));
        assertThat(whole.oneTimeUnlockMaximum()).isEqualTo(Money.of(40_000));
        assertThat(unlocking(
                                newFund(ON, "82000"),
                                transferredOnMarch1()
                                        .transferredIn(Money.of(80_000))
                                        .oneTimeUnlocked(Money.of(30_000)))
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of(10_000));
        assertThat(unlocking(
                                newFund(ON, "82000"),
                                transferredOnMarch1()
                                        .transferredIn(Money.of(80_000))
                                        .oneTimeUnlocked(Money.of(45_000)))
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.ZERO);

        assertThat(unlocking(newFund(ON, "82000"), transferredOnMarch1()).oneTimeUnlockMaximum())
                .isEqualTo(Money.of(41_000));
        assertThat(unlocking(newFund(ON, "100.01"), transferredOnMarch1()).oneTimeUnlockMaximum())
                .isEqualTo(Money.of("50.00"));
        assertThat(unlocking(newFund(ON, "82000"), transferredOnMarch1().applicationDate(LocalDate.parse("2026-04-30")))
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.of("0.5"));
        var late =
                unlocking(newFund(ON, "82000"), transferredOnMarch1().applicationDate(LocalDate.parse("2026-05-01")));
        assertThat(late.oneTimeUnlockShare()).isEqualTo(Rate.ZERO);
        assertThat(late.oneTimeUnlockMaximum()).isEqualTo(Money.ZERO);
        assertThat(unlocking(newFund(ON, "82000"), transferredOnMarch1().applicationDate(LocalDate.parse("2026-02-28")))
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.ZERO);
        assertThat(unlocking(newFund(ON, "82000"), born("1966-06-15", "2026-03-20"))
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.ZERO);
        // No age is asked: a 30-year-old's transfer unlocks the same.
        assertThat(unlocking(
                                lif(ON, 30, "82000").firstYear(true),
                                born("1996-06-15", "2026-03-20").transferredInDate(LocalDate.parse("2026-03-01")))
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.of("0.5"));

        // A fund of an earlier year: the transfer's value is given, never read from January 1's balance.
        assertThat(refusals(lif(ON, 60, "82000").unlocking(transferredOnMarch1().build())))
                .containsExactly(refused(
                        "unlocking.transferredIn",
                        "must be given with transferredInDate after the fund's first year: the balance is January"
                                + " 1's"));
        assertThat(unlocking(lif(ON, 60, "82000"), transferredOnMarch1().transferredIn(Money.of(50_000)))
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of(25_000));
    }

    /**
     * Schedule 1.1 s. 8(3), (3.1), (3.2), each of the transfer the application is for: no unlock "if the assets are
     * transferred into the receiving fund from a life income fund or a locked-in retirement income fund", unless that
     * transfer was under a family law order, award or contract; none from a variable benefit account; none where they
     * were transferred under s. 21(2) of the Regulation (the commuted value that "must be transferred into a life
     * income fund"). Money that came from another fund earlier in the year is another transfer: it makes the year's
     * maximum nil (s. 6(3)) and takes nothing from a pension fund's transfer of March 1, half of which may move.
     */
    @Test
    void ontariosOneTimeUnlockIsDeniedTheTransfersItsExceptionsName() {
        var fromAnother = unlocking(newFund(ON, "80000"), transferredOnMarch1().transferredInFromAnotherLif(true));
        assertThat(fromAnother.oneTimeUnlockShare()).isEqualTo(Rate.ZERO);
        assertThat(fromAnother.oneTimeUnlockMaximum()).isEqualTo(Money.ZERO);
        var underFamilyLaw = unlocking(
                newFund(ON, "80000"),
                transferredOnMarch1().transferredInFromAnotherLif(true).fromAnotherLifUnderFamilyLaw(true));
        assertThat(underFamilyLaw.oneTimeUnlockShare()).isEqualTo(Rate.of("0.5"));
        assertThat(underFamilyLaw.oneTimeUnlockMaximum()).isEqualTo(Money.of(40_000));
        // Family law alone names no transfer from another fund: nothing is denied, so nothing changes.
        assertThat(unlocking(newFund(ON, "80000"), transferredOnMarch1().fromAnotherLifUnderFamilyLaw(true))
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of(40_000));

        var earlierMoney = limits(lif(ON, 60, "110000")
                .fromAnotherLif(Money.of(30_000))
                .unlocking(transferredOnMarch1().transferredIn(Money.of(80_000)).build()));
        assertThat(earlierMoney.findUnlocking().orElseThrow().oneTimeUnlockMaximum())
                .isEqualTo(Money.of(40_000));
        assertThat(earlierMoney.maximum().amount()).isEqualTo(Money.ZERO);

        var fromVariable = unlocking(newFund(ON, "80000"), transferredOnMarch1().fromVariableBenefitAccount(true));
        assertThat(fromVariable.oneTimeUnlockShare()).isEqualTo(Rate.ZERO);
        assertThat(fromVariable.oneTimeUnlockMaximum()).isEqualTo(Money.ZERO);
        var required =
                unlocking(newFund(ON, "80000"), transferredOnMarch1().fromTransferRequiredIntoLifeIncomeFund(true));
        assertThat(required.oneTimeUnlockShare()).isEqualTo(Rate.ZERO);
        assertThat(required.oneTimeUnlockMaximum()).isEqualTo(Money.ZERO);
    }

    /** A fund set up in 2026, its owner 60 at the year's end: its balance is what it was set up with. */
    private static WithdrawalLimitsRequest.Lif.LifBuilder<?, ?> newFund(
            LockedInJurisdiction jurisdiction, String balance) {
        return lif(jurisdiction, 60, balance).firstYear(true);
    }

    /** An application of March 20, 2026 for assets transferred in on March 1. */
    private static WithdrawalLimitsRequest.Unlocking.UnlockingBuilder transferredOnMarch1() {
        return born("1966-06-15", "2026-03-20").transferredInDate(LocalDate.parse("2026-03-01"));
    }

    /**
     * PBSR s. 20.3(1)(n): a restricted life income fund "established in the calendar year in which the holder of the
     * fund reaches 55 years of age or in any subsequent calendar year" may move "50% of the funds in that fund ...
     * within 60 days after the establishment": half of what the fund holds on the day ($82,000, whatever came in),
     * once, so nothing after a transfer was made. A life income fund (s. 20.1) has no such transfer. The year of 55 is
     * the year's difference: born December 31, 1971, 2026 is it; born a day later, not. Ontario's exceptions aren't
     * the federal law's. Established the December before, the funds in the fund on the application are given: January
     * 1's balance isn't them.
     */
    @Test
    void theFederalOneTimeUnlockIsHalfOfARestrictedFundsFunds() {
        var half = unlocking(
                newFund(FED, "80000").fund(RESTRICTED), transferredOnMarch1().fundsInFund(Money.of(82_000)));
        assertThat(half.oneTimeUnlockShare()).isEqualTo(Rate.of("0.5"));
        assertThat(half.oneTimeUnlockMaximum()).isEqualTo(Money.of(41_000));
        assertThat(unlocking(
                                newFund(FED, "80000").fund(RESTRICTED),
                                transferredOnMarch1().oneTimeUnlocked(Money.CENT))
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.ZERO);
        assertThat(unlocking(newFund(FED, "80000").fund(RESTRICTED), transferredOnMarch1())
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of(40_000));
        assertThat(unlocking(newFund(FED, "100.01").fund(RESTRICTED), transferredOnMarch1())
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of("50.00"));
        assertThat(unlocking(newFund(FED, "80000").fund(LIF), transferredOnMarch1())
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.ZERO);

        assertThat(unlocking(
                                lif(FED, 55, "80000").fund(RESTRICTED).firstYear(true),
                                born("1971-12-31", "2026-01-20").transferredInDate(LocalDate.parse("2026-01-05")))
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.of("0.5"));
        assertThat(unlocking(
                                lif(FED, 54, "80000").fund(RESTRICTED).firstYear(true),
                                born("1972-01-01", "2026-01-20").transferredInDate(LocalDate.parse("2026-01-05")))
                        .oneTimeUnlockShare())
                .isEqualTo(Rate.ZERO);

        var ontariosExceptions = unlocking(
                newFund(FED, "80000").fund(RESTRICTED),
                transferredOnMarch1()
                        .transferredInFromAnotherLif(true)
                        .fromVariableBenefitAccount(true)
                        .fromTransferRequiredIntoLifeIncomeFund(true)
                        .transferredIn(Money.of(10)));
        assertThat(ontariosExceptions.oneTimeUnlockMaximum()).isEqualTo(Money.of(40_000));

        var december = born("1966-06-15", "2026-01-30").transferredInDate(LocalDate.parse("2025-12-15"));
        assertThat(refusals(lif(FED, 60, "80500").fund(RESTRICTED).unlocking(december.build())))
                .containsExactly(refused(
                        "unlocking.fundsInFund",
                        "must be given with transferredInDate after the fund's first year: the balance is January"
                                + " 1's"));
        assertThat(unlocking(lif(FED, 60, "80500").fund(RESTRICTED), december.fundsInFund(Money.of(81_000)))
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of(40_500));
        // Ontario asks the transfer's value, not the funds'; the federal rule the funds', not the transfer's.
        assertThat(refusals(lif(FED, 60, "80500")
                        .fund(RESTRICTED)
                        .unlocking(born("1966-06-15", "2026-01-30")
                                .transferredInDate(LocalDate.parse("2025-12-15"))
                                .transferredIn(Money.of(80_000))
                                .build())))
                .extracting(ValidationError::field)
                .containsExactly("unlocking.fundsInFund");
    }

    /**
     * A small balance. Ontario (Schedule 1.1 s. 9(1)): at least 55 when the application is signed and every locked-in
     * account together "less than 40 per cent" of the year's YMPE, $29,840: $29,839.99 is, $29,840 isn't; withdrawn or
     * moved to an RRSP or RRIF. Federally (PBSR s. 20.1(1)(l)): in the calendar year of 55 or later and "less than or
     * equal to 50%", $37,300, paid to the holder. Not worked out without the total.
     */
    @Test
    void aSmallBalanceMayBeUnlocked() {
        var ontario = lif(ON, 60, "20000");
        var atFiftyFive = born("1971-06-15", "2026-06-15");

        var under = unlocking(ontario, atFiftyFive.lockedInTotal(Money.of("29839.99")))
                .findSmallBalance()
                .orElseThrow();
        assertThat(under.threshold()).isEqualTo(Money.of(29_840));
        assertThat(under.eligible()).isTrue();
        assertThat(under.transferAllowed()).isTrue();
        assertThat(unlocking(ontario, atFiftyFive.lockedInTotal(Money.of(29_840)))
                        .findSmallBalance()
                        .orElseThrow()
                        .eligible())
                .isFalse();
        assertThat(unlocking(ontario, born("1971-06-15", "2026-06-14").lockedInTotal(Money.of(100)))
                        .findSmallBalance()
                        .orElseThrow()
                        .eligible())
                .isFalse();
        assertThat(unlocking(ontario, born("1971-06-15", "2026-06-15")).findSmallBalance())
                .isEmpty();

        var federal = lif(FED, 55, "20000").fund(LIF);
        var inTheYear = born("1971-12-31", "2026-01-02");
        var at = unlocking(federal, inTheYear.lockedInTotal(Money.of(37_300)))
                .findSmallBalance()
                .orElseThrow();
        assertThat(at.threshold()).isEqualTo(Money.of(37_300));
        assertThat(at.eligible()).isTrue();
        assertThat(at.transferAllowed()).isFalse();
        assertThat(unlocking(federal, inTheYear.lockedInTotal(Money.of("37300.01")))
                        .findSmallBalance()
                        .orElseThrow()
                        .eligible())
                .isFalse();
        assertThat(unlocking(
                                lif(FED, 54, "20000").fund(LIF),
                                born("1972-01-01", "2026-12-31").lockedInTotal(Money.of(100)))
                        .findSmallBalance()
                        .orElseThrow()
                        .eligible())
                .isFalse();
    }

    /**
     * Past the published years the YMPE follows the wages given: 2028's at 3% is the Canada Pension Plan's own
     * projection of it, and Ontario's small balance 40% of that. What the unlocking read is the jurisdiction's rules,
     * with the YMPE's year where the total was given.
     */
    @Test
    void theSmallBalancesYmpeFollowsWagesPastThePublishedYears() {
        var wages = InflationIndex.of(Year.of(2027), Rate.of("0.03"));
        Money ympe = ContributionTablesTestUtils.of()
                .cpp()
                .forYear(Year.of(2028), wages)
                .getYmpe();
        assertThat(ympe).isGreaterThan(Money.of(76_700));

        var next = WithdrawalLimitsRequest.Lif.builder()
                .year(Year.of(2028))
                .jurisdiction(ON)
                .age(61)
                .ageAtYearEnd(62)
                .balance(Money.of(20_000));
        var facts = born("1966-06-15", "2028-03-01").lockedInTotal(Money.of(100));
        assertThat(unlocking(next, facts.wages(InflationIndexRequest.of(wages)))
                        .findSmallBalance()
                        .orElseThrow()
                        .threshold())
                .isEqualTo(ympe.times(Rate.of("0.4")).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        var flat = unlocking(next, born("1966-06-15", "2028-03-01").lockedInTotal(Money.of(100)));
        assertThat(flat.findSmallBalance().orElseThrow().threshold()).isEqualTo(Money.of(30_680));

        var withTotal =
                unlocking(lif(ON, 60, "20000"), born("1966-06-15", "2026-03-01").lockedInTotal(Money.of(100)));
        var without = unlocking(lif(ON, 60, "20000"), born("1966-06-15", "2026-03-01"));
        assertThat(withTotal.engine().tablesUsed().read())
                .hasSizeGreaterThan(without.engine().tablesUsed().read().size());
        assertThat(without.engine().tablesUsed().read()).isNotEmpty();
    }

    /**
     * Non-residency: "at least 24 months after his or her date of departure from Canada" (Schedule 1.1 s. 10(1)), "has
     * ceased to be a resident of Canada for at least two years" (PBSR s. 20.1(1)(n)): departed June 15, 2024, June 15,
     * 2026 is the first day. Ontario: "all the money"; federally "any amount". A shortened life expectancy: Ontario
     * "all or part" (s. 11(1)); federally the funds "in a lump sum" (s. 20.1(3)).
     */
    @Test
    void nonResidencyAndAShortenedLifeExpectancy() {
        var ontario = lif(ON, 60, "20000");
        var away = born("1966-06-15", "2026-06-15").departureFromCanada(LocalDate.parse("2024-06-15"));

        var twoYears = unlocking(ontario, away);
        assertThat(twoYears.nonResident()).isTrue();
        assertThat(twoYears.nonResidencyAllowsPart()).isFalse();
        assertThat(twoYears.shortenedLifeExpectancy()).isFalse();
        assertThat(twoYears.shortenedLifeExpectancyAllowsPart()).isTrue();
        assertThat(unlocking(ontario, away.applicationDate(LocalDate.parse("2026-06-14")))
                        .nonResident())
                .isFalse();
        assertThat(unlocking(ontario, born("1966-06-15", "2026-06-15")).nonResident())
                .isFalse();
        assertThat(unlocking(ontario, born("1966-06-15", "2026-06-15").shortenedLifeExpectancyStated(true))
                        .shortenedLifeExpectancy())
                .isTrue();

        var federal = unlocking(
                lif(FED, 60, "20000").fund(LIF),
                born("1966-06-15", "2026-06-15").departureFromCanada(LocalDate.parse("2024-06-15")));
        assertThat(federal.nonResident()).isTrue();
        assertThat(federal.nonResidencyAllowsPart()).isTrue();
        assertThat(federal.shortenedLifeExpectancyAllowsPart()).isFalse();
    }

    /**
     * The first year the account may be a LIF. Ontario (Schedule 1.1 s. 5(1), (1.1)): the earliest date the former
     * member could receive a pension under a plan the money came from, where given; otherwise 55. Federally no age is
     * set: the year of birth.
     */
    @Test
    void theEarliestYearOfALif() {
        var ontario = lif(ON, 60, "20000");

        assertThat(unlocking(ontario, born("1966-06-15", "2026-06-15")).earliestLifYear())
                .isEqualTo(Year.of(2021));
        assertThat(unlocking(
                                ontario,
                                born("1966-06-15", "2026-06-15").earliestPensionDate(LocalDate.parse("2016-09-01")))
                        .earliestLifYear())
                .isEqualTo(Year.of(2016));
        var federal = lif(FED, 60, "20000").fund(LIF);
        assertThat(unlocking(federal, born("1966-06-15", "2026-06-15")).earliestLifYear())
                .isEqualTo(Year.of(1966));
        assertThat(unlocking(
                                federal,
                                born("1966-06-15", "2026-06-15").earliestPensionDate(LocalDate.parse("2016-09-01")))
                        .earliestLifYear())
                .isEqualTo(Year.of(1966));
    }

    /**
     * What the request refuses: an age at the year's end that isn't January 1's or one more; a year of establishment
     * after the year, or at odds with firstYear; a transferring fund's earnings in any year but the one after the fund
     * was established; an application outside the year; a LIF year before the first stored maximum's.
     */
    @Test
    void whatTheRequestRefuses() {
        String yearEnd = "must be the age on January 1 or one more";
        assertThat(refusals(lif(ON, 65, "1000").age(63))).containsExactly(refused("ageAtYearEnd", yearEnd));
        assertThat(refusals(lif(ON, 65, "1000").age(66))).containsExactly(refused("ageAtYearEnd", yearEnd));
        assertThat(refusals(lif(ON, 65, "1000").age(65))).isEmpty();

        assertThat(refusals(lif(ON, 65, "1000").yearEstablished(Year.of(2027))))
                .containsExactly(refused("yearEstablished", "must not be after the year"));
        String exactly = "must be the year exactly when firstYear is true";
        assertThat(refusals(lif(ON, 65, "1000").yearEstablished(Year.of(2026))))
                .containsExactly(refused("yearEstablished", exactly));
        assertThat(refusals(lif(ON, 65, "1000").firstYear(true).yearEstablished(Year.of(2025))))
                .containsExactly(refused("yearEstablished", exactly));
        assertThat(refusals(lif(ON, 65, "1000").firstYear(true).yearEstablished(Year.of(2026))))
                .isEmpty();
        assertThat(refusals(lif(ON, 65, "1000").yearEstablished(Year.of(2020)))).isEmpty();

        String after = "must be the year after the fund was established (yearEstablished)";
        var transferring = lif(ON, 65, "1000").lastYearTransferringFundEarnings(Money.of(1));
        assertThat(refusals(transferring)).containsExactly(refused("lastYearTransferringFundEarnings", after));
        assertThat(refusals(transferring.yearEstablished(Year.of(2024))))
                .containsExactly(refused("lastYearTransferringFundEarnings", after));
        assertThat(refusals(transferring.yearEstablished(Year.of(2025)))).isEmpty();
        assertThat(refusals(lif(ON, 65, "1000")
                        .firstYear(true)
                        .yearEstablished(Year.of(2026))
                        .lastYearTransferringFundEarnings(Money.of(-1))))
                .containsExactly(refused("lastYearTransferringFundEarnings", after));

        assertThat(refusals(WithdrawalLimitsRequest.Lif.builder()
                        .jurisdiction(ON)
                        .age(66)
                        .ageAtYearEnd(67)
                        .balance(Money.of(100_000))
                        .yearEstablished(Year.of(2024))
                        .lastYearTransferringFundEarnings(Money.of(6_000))))
                .containsExactly(refused("lastYearTransferringFundEarnings", after));

        assertThat(refusals(lif(ON, 65, "1000")
                        .unlocking(born("1961-06-15", "2025-12-31").build())))
                .extracting(ValidationError::message)
                .containsExactly("must be in the year");
        assertThat(refusals(lif(ON, 65, "1000").year(Year.of(2025))))
                .containsExactly(refused("year", "must be 2026 or later: no earlier year's figures are stored"));
        assertThat(refusals(rrif(126, "1000")))
                .extracting(ValidationError::field)
                .containsExactly("age");
        assertThat(refusals(rrif(-1, "-5")))
                .containsExactlyInAnyOrder(
                        refused("age", "must be greater than or equal to 0"),
                        refused("balance", "must be greater than or equal to 0"));
        assertThat(refusals(
                        lif(ON, 65, "1000").firstYear(true).firstYearMonths(13).fromAnotherLif(Money.of(-1))))
                .containsExactlyInAnyOrder(
                        refused("firstYearMonths", "must be less than or equal to 12"),
                        refused("fromAnotherLif", "must be greater than or equal to 0"));
    }

    /**
     * The kind of fund is one its jurisdiction's legislation names, and where there are two (federally), it is given
     * with what reads it: the unlocking, or money from another fund at set-up. And where the one-time share is of what
     * was transferred in (Ontario), what was already unlocked comes with the transfer's value.
     */
    @Test
    void theKindOfFundAndTheTransfersValueWhereTheyAreRead() {
        assertThat(refusals(lif(FED, 65, "1000").fund("LOCKED_IN_RETIREMENT_INCOME_FUND")))
                .containsExactly(refused("fund", "must be one of " + LIF + ", " + RESTRICTED));
        assertThat(refusals(lif(ON, 65, "1000").fund(RESTRICTED)))
                .containsExactly(refused("fund", "must be one of " + LIF));
        String given = "must be given: " + LIF + ", " + RESTRICTED;
        assertThat(refusals(lif(FED, 65, "1000")
                        .unlocking(born("1961-06-15", "2026-06-15").build())))
                .containsExactly(refused("fund", given));
        assertThat(refusals(lif(FED, 65, "1000").firstYear(true).fromAnotherLifAtSetUp(Money.CENT)))
                .containsExactly(refused("fund", given));
        assertThat(refusals(lif(FED, 65, "1000"))).isEmpty();
        assertThat(refusals(lif(ON, 65, "1000")
                        .unlocking(born("1961-06-15", "2026-06-15").build())))
                .isEmpty();
        assertThat(refusals(lif(ON, 65, "1000").fund(LIF))).isEmpty();

        var unlocked = born("1961-06-15", "2026-06-15").oneTimeUnlocked(Money.CENT);
        assertThat(refusals(lif(ON, 65, "1000").unlocking(unlocked.build())))
                .containsExactly(refused(
                        "unlocking.oneTimeUnlocked",
                        "must come with transferredIn: the balance is already less what earlier applications took of"
                                + " the transfer"));
        assertThat(refusals(lif(ON, 65, "1000")
                        .unlocking(unlocked.transferredIn(Money.of(2_000)).build())))
                .isEmpty();
        assertThat(refusals(lif(FED, 65, "1000")
                        .fund(RESTRICTED)
                        .unlocking(born("1961-06-15", "2026-06-15")
                                .oneTimeUnlocked(Money.CENT)
                                .build())))
                .isEmpty();
    }

    /**
     * The rules run on a request not yet validated: what is missing is reported as missing by its own constraint, and
     * no rule trips on it.
     */
    @Test
    void aMissingFieldIsReportedAsMissingAlone() {
        assertThat(refusals(WithdrawalLimitsRequest.Lif.builder()
                        .year(Year.of(2026))
                        .jurisdiction(null)
                        .lastYearTransferringFundEarnings(null)
                        .fromAnotherLifAtSetUp(null)
                        .unlocking(WithdrawalLimitsRequest.Unlocking.builder()
                                .oneTimeUnlocked(null)
                                .build())))
                .extracting(ValidationError::message)
                .containsOnly("must not be null");
        assertThat(new YearEndAge.Validator().isValid(null, null)).isTrue();
        assertThat(new EstablishedYear.Validator().isValid(null, null)).isTrue();
        assertThat(new FundOfJurisdiction.Validator(WithdrawalLimitsTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new OneTimeUnlockedOfTransfer.Validator(WithdrawalLimitsTestUtils.RULES).isValid(null, null))
                .isTrue();
    }

    /** What the endpoint offers: each jurisdiction with its kinds of fund, and the tables a year reads. */
    @Test
    void theJurisdictionsOfferedAndTheYearsTables() {
        var offered = WithdrawalLimitsTestUtils.RULES.offered();

        assertThat(offered.jurisdictions()).containsExactly(ON, FED);
        assertThat(offered.defaultJurisdiction()).isEqualTo(ON);
        assertThat(offered.funds().get(ON)).containsExactly(LIF);
        assertThat(offered.funds().get(FED)).containsExactly(LIF, RESTRICTED);
        assertThat(WithdrawalLimitsTestUtils.CALCULATOR
                        .tablesUsed(Year.of(2026))
                        .read())
                .hasSizeGreaterThanOrEqualTo(3);
    }

    /**
     * The rules are each jurisdiction's own, read from its file, so the engine works a combination neither stored
     * jurisdiction has. Ontario's file changed for each: money from another fund left out of the one-time unlock with
     * no family-law exception; a first year not prorated; last year's earnings counted but not a transferring fund's.
     */
    @Test
    void aJurisdictionsOwnCombinationOfRules() {
        var noFamilyLaw = WithdrawalLimitsTestUtils.standIn(
                rules -> rules.toBuilder()
                        .unlocking(rules.getUnlocking().toBuilder()
                                .oneTimeUnlock(rules.getUnlocking().getOneTimeUnlock().toBuilder()
                                        .allowedForMoneyFromAnotherLifUnderFamilyLaw(false)
                                        .build())
                                .build())
                        .build(),
                formula -> formula);
        var request = newFund(ON, "80000")
                .unlocking(transferredOnMarch1()
                        .transferredInFromAnotherLif(true)
                        .fromAnotherLifUnderFamilyLaw(true)
                        .build())
                .build();
        assertThat(((LifLimits) noFamilyLaw.calculate(request))
                        .findUnlocking()
                        .orElseThrow()
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.ZERO);

        var notProrated = WithdrawalLimitsTestUtils.standIn(
                rules -> rules.toBuilder()
                        .lifMaximum(rules.getLifMaximum().toBuilder()
                                .firstYearProrated(false)
                                .build())
                        .build(),
                formula -> formula);
        assertThat(((LifLimits) notProrated.calculate(lif(ON, 89, "20600")
                                .firstYear(true)
                                .firstYearMonths(3)
                                .build()))
                        .maximum()
                        .amount())
                .isEqualTo(Money.of(10_600));

        var ownEarningsOnly = WithdrawalLimitsTestUtils.standIn(
                rules -> rules,
                formula -> formula.toBuilder()
                        .transferringFundEarningsAllowed(false)
                        .build());
        assertThat(((LifLimits) ownEarningsOnly.calculate(lif(ON, 89, "20600")
                                .yearEstablished(Year.of(2025))
                                .lastYearEarnings(Money.of(11_000))
                                .lastYearTransferringFundEarnings(Money.of(3_000))
                                .build()))
                        .maximum()
                        .amount())
                .isEqualTo(Money.of(11_000));
    }

    /**
     * Before the year is filled in and before a missing field is refused, the request's own rules judge only what is
     * there: with no year, the year of establishment and the application's date have nothing to be held against; with
     * no age, no fund's jurisdiction or no amount, the rule that reads it is silent and its own constraint speaks.
     */
    @Test
    void theRulesJudgeOnlyWhatIsThere() {
        var noYear = WithdrawalLimitsRequest.Lif.builder()
                .jurisdiction(ON)
                .age(64)
                .ageAtYearEnd(65)
                .balance(Money.of(1_000))
                .yearEstablished(Year.of(2030))
                .unlocking(born("1961-06-15", "2031-06-15").build())
                .build();
        assertThat(WithdrawalLimitsTestUtils.VALIDATOR.validate(noYear)).isEmpty();
        var transferringNoYear = WithdrawalLimitsRequest.Lif.builder()
                .jurisdiction(ON)
                .age(64)
                .ageAtYearEnd(65)
                .balance(Money.of(1_000))
                .yearEstablished(Year.of(2030))
                .lastYearTransferringFundEarnings(Money.of(1))
                .build();
        assertThat(WithdrawalLimitsTestUtils.VALIDATOR.validate(transferringNoYear))
                .isEmpty();

        assertThat(refusals(lif(ON, 65, "1000").age(null))).containsExactly(refused("age", "must not be null"));
        assertThat(refusals(lif(ON, 65, "1000").ageAtYearEnd(null)))
                .containsExactly(refused("ageAtYearEnd", "must not be null"));
        assertThat(refusals(lif(FED, 65, "1000").fromAnotherLifAtSetUp(null)))
                .containsExactly(refused("fromAnotherLifAtSetUp", "must not be null"));
        assertThat(refusals(lif(ON, 65, "1000")
                        .unlocking(born("1961-06-15", "2026-06-15")
                                .oneTimeUnlocked(null)
                                .build())))
                .containsExactly(refused("unlocking.oneTimeUnlocked", "must not be null"));
        assertThat(refusals(lif(null, 65, "1000")
                        .unlocking(born("1961-06-15", "2026-06-15")
                                .oneTimeUnlocked(Money.CENT)
                                .build())))
                .containsExactly(refused("jurisdiction", "must not be null"));
    }

    /**
     * What a year read is told with its figures: a LIF's maximum reads its jurisdiction's formula for the year, and
     * its rules only where they decide (a first year of fewer than 12 months, or money from another fund); the
     * unlocking's tables are added to the limits'; and the year's tables are every jurisdiction's.
     */
    @Test
    void theTablesAResponseRead() {
        int plain = tablesRead(lif(ON, 89, "20600"));

        assertThat(tablesRead(lif(ON, 89, "20600").firstYear(true))).isLessThan(plain);
        assertThat(tablesRead(lif(ON, 89, "20600").firstYearMonths(3))).isEqualTo(plain);
        assertThat(tablesRead(lif(ON, 89, "20600").fromAnotherLifAtSetUp(Money.of(1))))
                .isEqualTo(plain);
        assertThat(tablesRead(lif(ON, 89, "20600").fromAnotherLif(Money.of(1)))).isEqualTo(plain + 1);
        int first = tablesRead(lif(ON, 89, "20600").firstYear(true));
        assertThat(tablesRead(lif(ON, 89, "20600").firstYear(true).firstYearMonths(11)))
                .isEqualTo(first + 1);
        assertThat(tablesRead(lif(ON, 89, "20600").firstYear(true).fromAnotherLifAtSetUp(Money.of(1))))
                .isEqualTo(first + 1);

        var withUnlocking = limits(lif(ON, 89, "20600")
                .unlocking(born("1937-06-15", "2026-03-01")
                        .lockedInTotal(Money.of(100))
                        .build()));
        assertThat(withUnlocking.engine().tablesUsed().read())
                .containsAll(withUnlocking
                        .findUnlocking()
                        .orElseThrow()
                        .engine()
                        .tablesUsed()
                        .read())
                .hasSizeGreaterThan(plain);

        assertThat(WithdrawalLimitsTestUtils.CALCULATOR
                        .tablesUsed(Year.of(2026))
                        .read())
                .containsAll(limits(lif(ON, 89, "20600")).engine().tablesUsed().read())
                .containsAll(limits(lif(FED, 89, "20600")).engine().tablesUsed().read());
        // A calculator's year is worked out once and kept: one built here reads its jurisdiction's afresh.
        var fresh = WithdrawalLimitsTestUtils.standIn(rules -> rules, formula -> formula);
        assertThat(fresh.tablesUsed(Year.of(2026)).read())
                .containsAll(fresh.calculate(lif(ON, 89, "20600").build())
                        .engine()
                        .tablesUsed()
                        .read());
    }

    private static int tablesRead(WithdrawalLimitsRequest.Lif.LifBuilder<?, ?> request) {
        return limits(request).engine().tablesUsed().read().size();
    }

    /**
     * Where the legislation doesn't leave money from another fund out of the one-time unlock, half of all that was
     * transferred in may move; every jurisdiction's maximums are stored for the same years, or none is read; a request
     * knows its kind and has no year until the calculator fills it in; and a response takes the warnings of the
     * amounts taken.
     */
    @Test
    void theRestOfWhatTheTypesSay() {
        var notDenied = WithdrawalLimitsTestUtils.standIn(
                rules -> rules.toBuilder()
                        .unlocking(rules.getUnlocking().toBuilder()
                                .oneTimeUnlock(rules.getUnlocking().getOneTimeUnlock().toBuilder()
                                        .deniedForMoneyFromAnotherLif(false)
                                        .build())
                                .build())
                        .build(),
                formula -> formula);
        assertThat(((LifLimits) notDenied.calculate(newFund(ON, "80000")
                                .unlocking(transferredOnMarch1()
                                        .transferredInFromAnotherLif(true)
                                        .build())
                                .build()))
                        .findUnlocking()
                        .orElseThrow()
                        .oneTimeUnlockMaximum())
                .isEqualTo(Money.of(40_000));

        // A file that asks an age of the one-time unlock and doesn't say how it is counted isn't read.
        assertThatThrownBy(() -> WithdrawalLimitsTestUtils.standIn(
                        rules -> rules.toBuilder()
                                .unlocking(rules.getUnlocking().toBuilder()
                                        .oneTimeUnlock(rules.getUnlocking().getOneTimeUnlock().toBuilder()
                                                .minAge(55)
                                                .build())
                                        .build())
                                .build(),
                        formula -> formula))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("minAge is given without its minAgeTest");

        var otherYears = WithdrawalLimitsTestUtils.FEDERAL.toBuilder()
                .maximums(ByYear.of(Map.of(
                        Year.of(2027),
                        WithdrawalLimitsTestUtils.FEDERAL.maximums().forYear(Year.of(2026)))))
                .build();
        assertThatThrownBy(() -> LifMaximumRules.of(List.of(WithdrawalLimitsTestUtils.ONTARIO, otherYears)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(rrif(65, "1000").build().getType()).isEqualTo(WithdrawalLimitsRequest.Type.RRIF);
        assertThat(lif(ON, 65, "1000").build().getType()).isEqualTo(WithdrawalLimitsRequest.Type.LIF);
        var noYear = WithdrawalLimitsRequest.Rrif.builder()
                .age(65)
                .balance(Money.of(1_000))
                .build();
        assertThatThrownBy(noYear::getYear)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No year until the calculator fills it in");
        assertThat(noYear.yearsRead()).isEmpty();
        assertThat(lif(ON, 65, "1000").build().yearsRead()).hasSize(1);
        assertThat(WithdrawalLimitsRequest.Lif.builder()
                        .age(64)
                        .ageAtYearEnd(65)
                        .balance(Money.of(1_000))
                        .build()
                        .yearsRead())
                .isEmpty();

        var warning = Warning.of(Year.of(2026), "TAKEN", List.of(), "an amount was taken");
        assertThat(((RrifLimits) WithdrawalLimitsTestUtils.calculate(
                                rrif(65, "1000").build()))
                        .withAmountsTaken(List.of(warning))
                        .warnings())
                .containsExactly(warning);
        assertThat(limits(lif(ON, 65, "1000"))
                        .withAmountsTaken(List.of(warning))
                        .warnings())
                .containsExactly(warning);
    }

    /**
     * Read afresh from their files (a fixture built once would answer for a reading that failed): the factors, the
     * first year they are for and 2020's share; and a calculator's year reads every jurisdiction's tables.
     */
    @Test
    void theRulesAsTheirFilesGiveThem() {
        var factors = new RegisteredBeanConfig().rrifMinimumRules(ReferenceDataTestUtils.of());
        assertThat(factors.firstYear()).isEqualTo(Year.of(2015));
        assertThat(factors.rate(71, false)).isEqualTo(Rate.of("0.0528"));
        assertThat(factors.rate(94, false)).isEqualTo(Rate.of("0.1879"));
        assertThat(factors.minimum(Year.of(2020), Money.of(100_000), 71, false)).isEqualTo(Money.of(3_960));
        assertThat(factors.minimum(Year.of(2021), Money.of(100_000), 71, false)).isEqualTo(Money.of(5_280));
        assertThat(factors.used().read()).hasSize(1);

        var calculator = new RegisteredBeanConfig()
                .withdrawalLimitsCalculator(
                        factors,
                        List.of(WithdrawalLimitsTestUtils.FEDERAL, WithdrawalLimitsTestUtils.ONTARIO),
                        WithdrawalLimitsTestUtils.RULES,
                        "test");
        assertThat(calculator.tablesUsed(Year.of(2026)).read())
                .containsAll(limits(lif(ON, 89, "20600")).engine().tablesUsed().read())
                .containsAll(limits(lif(FED, 89, "20600")).engine().tablesUsed().read())
                .hasSizeGreaterThan(limits(lif(ON, 89, "20600"))
                        .engine()
                        .tablesUsed()
                        .read()
                        .size());
    }
}
