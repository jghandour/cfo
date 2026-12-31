package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.DividendType.ELIGIBLE;
import static com.jagsits.financial.common.DividendType.NON_ELIGIBLE;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 74.4(2), worked from the Act before the engine ran: (d) the interest at the prescribed rate on the
 * outstanding amount for each period, over the year's days (2026 has 365), less (e), (f) and (g); the 2026 gross-ups
 * (s. 82(1)(b)) 15% on a dividend other than eligible and 38% on an eligible one.
 */
class CorporateAttributionCalculatorTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private final CorporateAttributionCalculator calculator = CorporateAttributionTestUtils.CALCULATOR;
    private final CorporateAttributionNormalizer normalizer = CorporateAttributionTestUtils.NORMALIZER;

    /**
     * 100,000 outstanding all year at 3%: (d) 3,000. Less (e) 200 of interest received and (f) 1,000 of non-eligible
     * dividends on the shares, grossed up 15% to 1,150: 1,650 deemed interest.
     */
    @Test
    void interestAtThePrescribedRateLessWhatReducesIt() {
        var response = calculator.calculate(request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .interestReceived(Money.of(200))
                .dividendsOnShares(List.of(dividend(1_000, NON_ELIGIBLE, false)))
                .build());

        assertThat(response.prescribedInterest()).isEqualTo(Money.of(3_000));
        assertThat(response.dividendsOnShares()).isEqualTo(Money.of(1_150));
        assertThat(response.deemedInterest()).isEqualTo(Money.of(1_650));
    }

    /**
     * 90 days at 3% (January to March) and 91 at 4% (April to June) on 100,000: 3,000 x 90 / 365 + 4,000 x 91 / 365 =
     * 739.73 + 997.26 = 1,736.99. The rule doesn't apply in the second half: no interest then.
     */
    @Test
    void eachPeriodAtItsOwnRate() {
        var response = calculator.calculate(request()
                .periods(List.of(period(1, 1, 3, 31, "0.03"), period(4, 1, 6, 30, "0.04")))
                .build());

        assertThat(response.deemedInterest()).isEqualTo(Money.of("1736.99"));
    }

    /**
     * A dividend deemed by s. 84 isn't in (f). The designated person's 2,000 of eligible dividends in split income,
     * grossed up 38% to 2,760, reduce it only when they're a specified individual ((g)): 3,000 - 2,760 = 240; not
     * resident in Canada at the year's end, they're none ("specified individual" (a)): 3,000.
     */
    @Test
    void splitIncomeReducesItOnlyForASpecifiedIndividual() {
        var request = request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .dividendsOnShares(List.of(dividend(5_000, NON_ELIGIBLE, true)))
                .persons(List.of(SAM.withSplitIncomeDividends(List.of(dividend(2_000, ELIGIBLE, false)))))
                .build();
        var abroad = request.getPersons().getFirst().withNotResidentInCanada(true);

        var specified = calculator.calculate(request);
        var not = calculator.calculate(request.withPersons(List.of(abroad)));

        assertThat(specified.dividendsOnShares()).isEqualTo(Money.ZERO);
        assertThat(specified.splitIncome()).isEqualTo(Money.of(2_760));
        assertThat(specified.deemedInterest()).isEqualTo(Money.of(240));
        assertThat(not.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(not.deemedInterest()).isEqualTo(Money.of(3_000));
    }

    /** "The amount, if any, by which (d) exceeds": reductions beyond it leave none. */
    @Test
    void reductionsBeyondTheInterestLeaveNone() {
        var response = calculator.calculate(request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .dividendsOnShares(List.of(dividend(10_000, NON_ELIGIBLE, false)))
                .build());

        assertThat(response.deemedInterest()).isEqualTo(Money.ZERO);
    }

    /**
     * s. 248(1) "specified shareholder": 10% of a class's issued shares "at any time in the year". Sam owning 999 of
     * 10,000 (9.99%) all year is none, and the rule applies in no period: nil. Owning 1,000 from July: one in the
     * year, so throughout it: 3,000.
     */
    @Test
    void aPeriodAppliesOnlyWithASpecifiedShareholder() {
        var below = SAM.withSharesOwned(List.of(shares(999, 10_000)));
        var request = request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .persons(List.of(below))
                .build();

        assertThat(calculator.calculate(request).deemedInterest()).isEqualTo(Money.ZERO);
        assertThat(calculator
                        .calculate(request.withPersons(
                                List.of(below.withSharesOwned(List.of(shares(999, 10_000), shares(1_000, 10_000))))))
                        .deemedInterest())
                .isEqualTo(Money.of(3_000));
    }

    /** s. 74.4(3) reads a transfer's facts or a loan's: one of them. */
    @Test
    void aTransferAndALoanTogetherAreRefused() {
        var both = request()
                .transfer(CorporateAttributionRequest.Transfer.builder()
                        .date(LocalDate.parse("2025-06-30"))
                        .fairMarketValue(Money.of(100_000))
                        .consideration(Money.ZERO)
                        .build())
                .build();

        assertThatThrownBy(() -> normalizer.normalize(both)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> normalizer.normalize(both.withLoan(null).withTransfer(null)))
                .isInstanceOf(InvalidRequestException.class);
    }

    /** Reg. 4301(c)'s rate is a whole percent ((a)(i) rounds to the next higher one): a finer one is refused. */
    @Test
    void aPrescribedRateFinerThanAWholePercentIsRefused() {
        var whole = request().periods(List.of(period(1, 1, 12, 31, "0.03"))).build();

        assertThatCode(() -> normalizer.normalize(whole)).doesNotThrowAnyException();
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .periods(List.of(period(1, 1, 12, 31, "0.0301")))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    /**
     * A spouse living separate and apart on a breakdown from July 1 (s. 74.5(4)) and a child turning 18 on July 1 (s.
     * 74.5(5)(b)) are designated persons January 1 to June 30 only: 3,000 x 181 / 365 = 1,487.67.
     */
    @Test
    void aDesignatedPersonOnlyOnTheirDays() {
        var apart = SAM.withLivingApartPeriods(List.of(dates(7, 1, 12, 31)));
        var child = SAM.withSpousePeriods(List.of()).withBirthDate(LocalDate.parse("2008-07-01"));

        for (var person : List.of(apart, child)) {
            var response = calculator.calculate(request()
                    .periods(List.of(period(1, 1, 12, 31, "0.03")))
                    .persons(List.of(person))
                    .build());
            assertThat(response.deemedInterest()).isEqualTo(Money.of("1487.67"));
        }
    }

    /**
     * s. 74.4(3)(b): 100,000 owed, 40,000 repaid on March 31, from April 1: 3,000 x 90 / 365 + 1,800 x 275 / 365 =
     * 739.73 + 1,356.16 = 2,095.89.
     */
    @Test
    void aRepaymentReducesTheOutstandingAmountFromTheDayAfter() {
        var response = calculator.calculate(request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .loan(LOAN.withRepayments(List.of(CorporateAttributionRequest.Receipt.builder()
                        .date(LocalDate.parse("2026-03-31"))
                        .fairMarketValue(Money.of(40_000))
                        .build())))
                .build());

        assertThat(response.deemedInterest()).isEqualTo(Money.of("2095.89"));
    }

    /**
     * s. 74.4(2) applies only after the loan is made: a child turning 18 on June 1 ceases to be a designated person
     * before a July 1 advance (outstanding from July 2, 183 days at 3%: 100,000 x 3% x 183 / 365 = 1,504.11), so their
     * split-income dividends aren't subtracted under (g); a loan with no advances attributes nothing.
     */
    @Test
    void aLoanAttributesOnlyAfterItsFirstAdvanceAndNoneWithNoAdvances() {
        var child = CorporateAttributionRequest.Person.builder()
                .id(PersonId.of("child"))
                .sharesOwned(List.of(shares(100, 100)))
                .birthDate(LocalDate.parse("2008-06-01"))
                .splitIncomeDividends(List.of(dividend(1_000, ELIGIBLE, false)))
                .build();
        var julyLoan = CorporateAttributionRequest.Loan.builder()
                .advances(List.of(CorporateAttributionRequest.Advance.builder()
                        .date(LocalDate.parse("2026-07-01"))
                        .principalAmount(Money.of(100_000))
                        .build()))
                .build();

        var afterAdvance = calculator.calculate(request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .loan(julyLoan)
                .persons(List.of(SAM, child))
                .build());
        assertThat(afterAdvance.prescribedInterest()).isEqualTo(Money.of("1504.11"));
        assertThat(afterAdvance.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(afterAdvance.deemedInterest()).isEqualTo(Money.of("1504.11"));

        var noAdvances = calculator.calculate(request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .loan(CorporateAttributionRequest.Loan.builder().build())
                .persons(List.of(SAM.withSplitIncomeDividends(List.of(dividend(1_000, ELIGIBLE, false)))))
                .build());
        assertThat(noAdvances.prescribedInterest()).isEqualTo(Money.ZERO);
        assertThat(noAdvances.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(noAdvances.deemedInterest()).isEqualTo(Money.ZERO);
    }

    /**
     * (d) at an exact half cent, the year's days dividing its periods' sum once: 100,000 owed, 10,518.51 repaid
     * February 28, 568.26 April 30 and 1,917.58 July 31, each from the day after, at 3%. 100,000 x 59 + 89,481.49 x 61
     * + 88,913.23 x 92 + 86,995.65 x 153 = 32,848,722.50, x 3% / 365 = 2,699.895 exactly, 2,699.90 half up.
     */
    @Test
    void theYearsDaysDivideOnce() {
        var response = calculator.calculate(request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .loan(LOAN.withRepayments(List.of(
                        repayment("2026-02-28", "10518.51"),
                        repayment("2026-04-30", "568.26"),
                        repayment("2026-07-31", "1917.58"))))
                .build());

        assertThat(response.prescribedInterest()).isEqualTo(Money.of("2699.90"));
        assertThat(response.deemedInterest()).isEqualTo(Money.of("2699.90"));
    }

    private static CorporateAttributionRequest.Receipt repayment(String date, String amount) {
        return CorporateAttributionRequest.Receipt.builder()
                .date(LocalDate.parse(date))
                .fairMarketValue(Money.of(amount))
                .build();
    }

    @Test
    void aPeriodOutsideTheYearIsRefused() {
        var request = request()
                .periods(List.of(period(1, 1, 12, 31, "0.03").withEndDate(LocalDate.parse("2027-01-31"))))
                .build();

        assertThatThrownBy(() -> normalizer.normalize(request)).isInstanceOf(InvalidRequestException.class);
    }

    /** s. 74.4(2)(f) and (g) count taxable dividends (s. 89(1)): a capital dividend (s. 83(2)) is none. */
    @Test
    void aCapitalDividendIsRefused() {
        var request = request()
                .periods(List.of(period(1, 1, 12, 31, "0.03")))
                .dividendsOnShares(List.of(dividend(1_000, DividendType.CAPITAL, false)))
                .build();

        assertThatThrownBy(() -> normalizer.normalize(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .anySatisfy(error -> assertThat(error.field()).isEqualTo("dividendsOnShares[0].type")));
    }

    /** The gross-ups are the year's: 2024, before the first stored table (2025), is refused; 2025 is taken. */
    @Test
    void aYearBeforeTheFirstStoredIsRefused() {
        var before = request().year(Year.of(2024)).persons(List.of()).build();
        var first = request().year(Year.of(2025)).persons(List.of()).build();

        assertThatThrownBy(() -> normalizer.normalize(before))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .anySatisfy(error -> assertThat(error.field()).isEqualTo("year")));
        assertThatCode(() -> normalizer.normalize(first)).doesNotThrowAnyException();
    }

    /** Owning all of a class: a specified shareholder. */
    private static final CorporateAttributionRequest.Person SAM = CorporateAttributionRequest.Person.builder()
            .id(PersonId.of("sam"))
            .sharesOwned(List.of(shares(100, 100)))
            .birthDate(LocalDate.parse("1985-06-01"))
            .spousePeriods(List.of(dates(1, 1, 12, 31)))
            .build();

    /** 100,000 lent before the year. */
    private static final CorporateAttributionRequest.Loan LOAN = CorporateAttributionRequest.Loan.builder()
            .advances(List.of(CorporateAttributionRequest.Advance.builder()
                    .date(LocalDate.parse("2025-12-31"))
                    .principalAmount(Money.of(100_000))
                    .build()))
            .build();

    private static CorporateAttributionRequest.CorporateAttributionRequestBuilder request() {
        return CorporateAttributionRequest.builder()
                .year(YEAR)
                .interestReceived(Money.ZERO)
                .loan(LOAN)
                .persons(List.of(SAM));
    }

    private static CorporateAttributionRequest.SharesOwned shares(long owned, long issued) {
        return CorporateAttributionRequest.SharesOwned.builder()
                .owned(BigDecimal.valueOf(owned))
                .issued(BigDecimal.valueOf(issued))
                .build();
    }

    private static CorporateAttributionRequest.Period period(
            int fromMonth, int fromDay, int toMonth, int toDay, String rate) {
        return CorporateAttributionRequest.Period.builder()
                .startDate(LocalDate.of(2026, fromMonth, fromDay))
                .endDate(LocalDate.of(2026, toMonth, toDay))
                .prescribedRate(Rate.of(rate))
                .build();
    }

    private static CorporateAttributionRequest.Dates dates(int fromMonth, int fromDay, int toMonth, int toDay) {
        return CorporateAttributionRequest.Dates.builder()
                .startDate(LocalDate.of(2026, fromMonth, fromDay))
                .endDate(LocalDate.of(2026, toMonth, toDay))
                .build();
    }

    private static CorporateAttributionRequest.Dividend dividend(long amount, DividendType type, boolean section84) {
        return CorporateAttributionRequest.Dividend.builder()
                .amount(Money.of(amount))
                .type(type)
                .deemedBySection84(section84)
                .build();
    }

    /** s. 84(3): 10,000 paid to redeem shares whose paid-up capital is 1,000 is a 9,000 dividend; under it, none. */
    @Test
    void aRedemptionDeemsADividendOverThePaidUpCapital() {
        assertThat(calculator.deemedDividend(Money.of(10_000), Money.of(1_000))).isEqualTo(Money.of(9_000));
        assertThat(calculator.deemedDividend(Money.of(500), Money.of(1_000))).isEqualTo(Money.ZERO);
    }
}
