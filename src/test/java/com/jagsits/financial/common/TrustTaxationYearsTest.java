package com.jagsits.financial.common;

import static com.jagsits.financial.common.testing.TestUtils.day;

import java.time.Year;
import java.util.List;
import java.util.OptionalInt;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A trust's taxation years counted along its own, each case worked from ITA s. 249(1), (4.1), (5) and s. 104(13.4)(a).
 */
class TrustTaxationYearsTest implements WithAssertions {

    private static TrustTaxationYears estate(String death, String lastDayAsGraduatedRateEstate, String ends) {
        return TrustTaxationYears.FiscalPeriodsThenCalendarYears.builder()
                .ends(day(ends))
                .begins(day(death))
                .lastFiscalPeriodEnds(day(lastDayAsGraduatedRateEstate))
                .build();
    }

    private static TrustTaxationYears afterTheDeath(String lifetimeBeneficiaryDeath, String ends) {
        return TrustTaxationYears.AfterALifetimeBeneficiarysDeath.builder()
                .ends(day(ends))
                .lifetimeBeneficiaryDeath(day(lifetimeBeneficiaryDeath))
                .build();
    }

    /** s. 249(1)(c): every year a calendar year, so the years between two are the calendar years between them. */
    @Test
    void aTrustsYearsAreCalendarYears() {
        var years = TrustTaxationYears.calendar(Year.of(2026));

        assertThat(years.ends()).isEqualTo(day("2026-12-31"));
        assertThat(years.preceding()).contains(day("2025-12-31"));
        assertThat(years.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(years.yearsBefore(day("2019-12-31"))).isEqualTo(OptionalInt.of(7));
        assertThat(years.yearsBefore(day("2026-12-31"))).isEmpty();
        assertThat(years.yearsBefore(day("2025-06-30"))).isEmpty();
        assertThat(years.yearsAfter(day("2029-12-31"))).isEqualTo(OptionalInt.of(3));
        assertThat(years.yearsAfter(day("2025-12-31"))).isEmpty();
        assertThat(years.yearsAfter(day("2027-06-30"))).isEmpty();
        assertThat(years.getYearsBefore(day("2024-12-31"))).isEqualTo(2);
        assertThatIllegalArgumentException().isThrownBy(() -> years.getYearsBefore(day("2027-12-31")));
    }

    /**
     * A death April 15, 2023, the accounts made up to December 31, a graduated rate estate to April 15, 2026: years
     * ending December 31 of 2023, 2024 and 2025, April 15, 2026 (s. 249(4.1)(a)(i)), then each December 31.
     */
    @Test
    void anEstatesYearsWhileAGraduatedRateEstateEndOnItsAccountsDay() {
        var third = estate("2023-04-15", "2026-04-15", "2025-12-31");

        assertThat(third.preceding()).contains(day("2024-12-31"));
        assertThat(third.yearsBefore(day("2024-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(third.yearsBefore(day("2023-12-31"))).isEqualTo(OptionalInt.of(2));
        // No year of its ends on another day (s. 249(5)), nor before the death.
        assertThat(third.yearsBefore(day("2024-06-30"))).isEmpty();
        assertThat(third.yearsBefore(day("2022-12-31"))).isEmpty();
        assertThat(third.yearsAfter(day("2026-04-15"))).isEqualTo(OptionalInt.of(1));
        assertThat(third.yearsAfter(day("2026-12-31"))).isEqualTo(OptionalInt.of(2));
        assertThat(third.yearsAfter(day("2027-12-31"))).isEqualTo(OptionalInt.of(3));
        assertThat(third.yearsAfter(day("2026-06-30"))).isEmpty();

        var first = estate("2023-04-15", "2026-04-15", "2023-12-31");
        assertThat(first.preceding()).isEmpty();
        assertThat(first.yearsAfter(day("2024-12-31"))).isEqualTo(OptionalInt.of(1));
    }

    /**
     * The same estate's fourth year, the one April 15, 2026 ends, and its fifth and sixth, calendar years' (s.
     * 249(1)(c)).
     */
    @Test
    void theYearAnEstateStopsBeingAGraduatedRateEstateIsOneOfItsYears() {
        var fourth = estate("2023-04-15", "2026-04-15", "2026-04-15");
        assertThat(fourth.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(fourth.yearsBefore(day("2023-12-31"))).isEqualTo(OptionalInt.of(3));
        assertThat(fourth.yearsAfter(day("2026-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(fourth.yearsAfter(day("2028-12-31"))).isEqualTo(OptionalInt.of(3));
        // The year s. 249(4.1) cut short began the day after the accounts' day, December 31, 2025, where a loss year
        // or a carryover year names it.
        assertThat(((TrustTaxationYears.FiscalPeriodsThenCalendarYears) fourth)
                        .toBuilder().accountsMadeUpTo(day("2023-12-31")).build().preceding())
                .contains(day("2025-12-31"));
        // With accounts made up to June 30, the year before it ended June 30, 2025.
        assertThat(((TrustTaxationYears.FiscalPeriodsThenCalendarYears) fourth)
                        .toBuilder().accountsMadeUpTo(day("2024-06-30")).build().preceding())
                .contains(day("2025-06-30"));

        var fifth = estate("2023-04-15", "2026-04-15", "2026-12-31");
        assertThat(fifth.preceding()).contains(day("2026-04-15"));
        assertThat(fifth.yearsBefore(day("2026-04-15"))).isEqualTo(OptionalInt.of(1));
        assertThat(fifth.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(2));
        assertThat(fifth.yearsBefore(day("2023-12-31"))).isEqualTo(OptionalInt.of(4));
        assertThat(fifth.yearsBefore(day("2026-06-30"))).isEmpty();
        assertThat(fifth.yearsBefore(day("2023-04-14"))).isEmpty();

        // Where no loss year or carryover year names the accounts' day, the year before the fourth is named by the
        // day twelve months before its end, April 15, 2025, the earliest it can have ended (s. 249(5)); the fifth
        // year's return takes that day as the same year beside accounts made up to December 31: the second before it,
        // as the year ended December 31, 2025 is, where June 30, 2025 is no year's end.
        assertThat(fourth.preceding()).contains(day("2025-04-15"));
        var fifthToDecember31 = ((TrustTaxationYears.FiscalPeriodsThenCalendarYears) fifth)
                .toBuilder().accountsMadeUpTo(day("2024-12-31")).build();
        assertThat(fifthToDecember31.yearsBefore(day("2025-04-15"))).isEqualTo(OptionalInt.of(2));
        assertThat(fifthToDecember31.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(2));
        assertThat(fifthToDecember31.yearsBefore(day("2025-06-30"))).isEmpty();
        assertThat(fifthToDecember31.fiscalPeriodsAmong(
                        List.of(day("2024-12-31"), day("2025-04-15"), day("2026-04-15"))))
                .containsExactly(day("2024-12-31"));

        var sixth = estate("2023-04-15", "2026-04-15", "2027-12-31");
        assertThat(sixth.preceding()).contains(day("2026-12-31"));
        assertThat(sixth.yearsBefore(day("2026-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(sixth.yearsBefore(day("2026-04-15"))).isEqualTo(OptionalInt.of(2));
        assertThat(sixth.yearsBefore(day("2023-12-31"))).isEqualTo(OptionalInt.of(5));
    }

    /** A death December 31, 2022: its last day as a graduated rate estate is its accounts' day, no short year. */
    @Test
    void anEstatesLastDayAsAGraduatedRateEstateMayBeItsAccountsDay() {
        var after = estate("2022-12-31", "2025-12-31", "2026-12-31");

        assertThat(after.preceding()).contains(day("2025-12-31"));
        assertThat(after.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(after.yearsBefore(day("2024-12-31"))).isEqualTo(OptionalInt.of(2));
        assertThat(after.yearsBefore(day("2022-12-31"))).isEqualTo(OptionalInt.of(4));
    }

    /**
     * A death March 1, 2022, each year twelve months from it: they end February 28, 2023, February 29, 2024 and
     * February 28, 2025, the month's last day each year. The return of the year ended February 29, 2024 says so
     * itself: no year of that estate's ended February 28, 2028 or 2024.
     */
    @Test
    void anEstatesYearsEndingInFebruaryFollowTheMonthsLastDay() {
        var second = estate("2022-03-01", "2025-03-01", "2024-02-29");
        assertThat(second.yearsBefore(day("2023-02-28"))).isEqualTo(OptionalInt.of(1));
        assertThat(second.preceding()).contains(day("2023-02-28"));
        assertThat(second.yearsAfter(day("2025-02-28"))).isEqualTo(OptionalInt.of(1));

        var third = estate("2022-03-01", "2025-03-01", "2025-02-28");
        assertThat(third.yearsBefore(day("2024-02-29"))).isEqualTo(OptionalInt.of(1));
        assertThat(third.yearsBefore(day("2023-02-28"))).isEqualTo(OptionalInt.of(2));
        assertThat(third.preceding()).contains(day("2024-02-29"));

        // The return of a year after the last of them, a loss year naming the 29th: the 28th of 2024 is no year's end.
        var after = ((TrustTaxationYears.FiscalPeriodsThenCalendarYears)
                        estate("2022-03-01", "2025-03-01", "2025-12-31"))
                .toBuilder().accountsMadeUpTo(day("2024-02-29")).build();
        assertThat(after.yearsBefore(day("2023-02-28"))).isPresent();
        assertThat(after.yearsBefore(day("2025-02-28"))).isPresent();
        assertThat(after.yearsBefore(day("2024-02-28"))).isEmpty();
    }

    /**
     * s. 249(5) caps the period at twelve months and holds its end to one time of the year; it doesn't ask for a
     * month's end. A death March 10, 2023, the accounts made up to February 28: the first period ends February 28,
     * 2024, the second runs from February 29, 2024 to February 28, 2025 (twelve months), the third to February 28,
     * 2026, and March 10, 2026 ends the estate's 36 months (s. 249(4.1)(a)(i)). The return of the year ended February
     * 28, 2025 has the year ended February 28, 2024 immediately before it. From it to the year ended December 31,
     * 2026: February 28, 2025, February 28, 2026, March 10, 2026 and December 31, 2026, four. One February day a
     * year: with a year ended February 28, 2024, none ended February 29, 2024.
     */
    @Test
    void anEstatesAccountsMayBeMadeUpToFebruary28() {
        var first = estate("2023-03-10", "2026-03-10", "2024-02-28");
        assertThat(first.preceding()).isEmpty();
        assertThat(first.yearsAfter(day("2025-02-28"))).isEqualTo(OptionalInt.of(1));
        assertThat(first.yearsAfter(day("2026-02-28"))).isEqualTo(OptionalInt.of(2));

        var second =
                (TrustTaxationYears.FiscalPeriodsThenCalendarYears) estate("2023-03-10", "2026-03-10", "2025-02-28");
        assertThat(second.yearsBefore(day("2024-02-28"))).isEqualTo(OptionalInt.of(1));
        assertThat(second.toBuilder()
                        .accountsMadeUpTo(day("2024-02-28"))
                        .build()
                        .preceding())
                .contains(day("2024-02-28"));

        var third = estate("2023-03-10", "2026-03-10", "2026-02-28");
        assertThat(third.yearsBefore(day("2024-02-28"))).isEqualTo(OptionalInt.of(2));

        var fifth = ((TrustTaxationYears.FiscalPeriodsThenCalendarYears)
                        estate("2023-03-10", "2026-03-10", "2026-12-31"))
                .toBuilder().accountsMadeUpTo(day("2024-02-28")).build();
        assertThat(fifth.yearsBefore(day("2024-02-28"))).isEqualTo(OptionalInt.of(4));
        assertThat(fifth.yearsBefore(day("2025-02-28"))).isEqualTo(OptionalInt.of(3));
        assertThat(fifth.yearsBefore(day("2024-02-29"))).isEmpty();

        // The year s. 249(4.1) cut short on March 10, 2028 of a death March 10, 2025 began the day after February 28,
        // 2028, where the accounts are made up to the 28th, a leap year's too.
        var cutShort = TrustTaxationYears.FiscalPeriodsThenCalendarYears.builder()
                .ends(day("2028-03-10"))
                .begins(day("2025-03-10"))
                .lastFiscalPeriodEnds(day("2028-03-10"))
                .accountsMadeUpTo(day("2028-02-28"))
                .build();
        assertThat(cutShort.preceding()).contains(day("2028-02-28"));
    }

    /**
     * A last fiscal period ending on leap-year February 29, 2028: stepping from February 28, 2027 reaches February 29,
     * 2028 (1 taxation year, not 2) when accounts follow month-end; when accounts are explicitly fixed to February 28
     * (leap-year 2024-02-28), February 28, 2028 is a full fiscal period before the 1-day stub ending February 29, 2028
     * (2 taxation years from 2027-02-28).
     */
    @Test
    void aLastFiscalPeriodEndingOnLeapYearsFebruary29DoesNotOvercount() {
        var lastPeriod = estate("2025-02-28", "2028-02-29", "2028-02-29");
        assertThat(lastPeriod.preceding()).contains(day("2027-02-28"));
        assertThat(lastPeriod.yearsBefore(day("2027-02-28"))).isEqualTo(OptionalInt.of(1));
        assertThat(lastPeriod.yearsBefore(day("2026-02-28"))).isEqualTo(OptionalInt.of(2));

        var laterCalendar = ((TrustTaxationYears.FiscalPeriodsThenCalendarYears)
                        estate("2025-02-28", "2028-02-29", "2029-12-31"))
                .toBuilder().accountsMadeUpTo(day("2027-02-28")).build();
        assertThat(laterCalendar.yearsBefore(day("2027-02-28"))).isEqualTo(OptionalInt.of(3));

        var fixedFeb28 = ((TrustTaxationYears.FiscalPeriodsThenCalendarYears)
                        estate("2024-01-01", "2028-02-29", "2028-02-29"))
                .toBuilder().accountsMadeUpTo(day("2024-02-28")).build();
        assertThat(fixedFeb28.preceding()).contains(day("2028-02-28"));
        assertThat(fixedFeb28.yearsBefore(day("2028-02-28"))).isEqualTo(OptionalInt.of(1));
        assertThat(fixedFeb28.yearsBefore(day("2027-02-28"))).isEqualTo(OptionalInt.of(2));

        // Carryback forward to a leap-year fixed Feb 28 (yearsAfter) and backward from a leap-year fixed Feb 28 end.
        assertThat(estate("2025-03-15", "2028-03-15", "2027-02-28").yearsAfter(day("2028-02-28")))
                .isEqualTo(OptionalInt.of(1));
        assertThat(estate("2025-03-15", "2028-03-15", "2026-02-28").yearsAfter(day("2028-02-28")))
                .isEqualTo(OptionalInt.of(2));
        assertThat(estate("2025-03-15", "2028-03-15", "2028-02-28").yearsBefore(day("2027-02-28")))
                .isEqualTo(OptionalInt.of(1));
    }

    /**
     * A trust has no taxation year before it was created: one created March 1, 2026 has its first year in 2026, none
     * preceding it, and one created March 1, 2025 has 2025 as its only earlier year. The same of an alter ego trust
     * created March 1, 2026 whose settlor died June 30, 2026: its first year ends on the death (s. 104(13.4)(a)), the
     * year that follows it has that one before it and no other.
     */
    @Test
    void aTrustHasNoYearBeforeItWasCreated() {
        var first = TrustTaxationYears.calendar(Year.of(2026), day("2026-03-01"));
        assertThat(first.preceding()).isEmpty();
        assertThat(first.yearsBefore(day("2025-12-31"))).isEmpty();
        assertThat(first.yearsAfter(day("2027-12-31"))).isEqualTo(OptionalInt.of(1));

        var second = TrustTaxationYears.calendar(Year.of(2026), day("2025-03-01"));
        assertThat(second.preceding()).contains(day("2025-12-31"));
        assertThat(second.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(second.yearsBefore(day("2024-12-31"))).isEmpty();

        var deathYear = TrustTaxationYears.AfterALifetimeBeneficiarysDeath.builder()
                .ends(day("2026-06-30"))
                .lifetimeBeneficiaryDeath(day("2026-06-30"))
                .created(day("2026-03-01"))
                .build();
        assertThat(deathYear.preceding()).isEmpty();
        assertThat(deathYear.yearsBefore(day("2025-12-31"))).isEmpty();
        var rest = deathYear.toBuilder().ends(day("2026-12-31")).build();
        assertThat(rest.preceding()).contains(day("2026-06-30"));
        assertThat(rest.yearsBefore(day("2026-06-30"))).isEqualTo(OptionalInt.of(1));
        assertThat(rest.yearsBefore(day("2025-12-31"))).isEmpty();
    }

    /**
     * s. 249(4.1)(a): a testamentary trust's fiscal periods ended with 2015. An estate of a death April 15, 2012 was
     * past its 36 months at "the first time after 2015", so its accounts' years, made up to June 30, end June 30 of
     * 2012 to 2015, then December 31, 2015 (the year (4.1) cuts short), then each December 31. From the year ended
     * June 30, 2014 to the one ended December 31, 2026: June 30, 2015, December 31, 2015 and the eleven of 2016 to
     * 2026, thirteen.
     */
    @Test
    void aTestamentaryTrustsFiscalPeriodsEndedWith2015() {
        var years = estate("2012-04-15", "2015-12-31", "2026-12-31");

        assertThat(years.yearsBefore(day("2014-06-30"))).isEqualTo(OptionalInt.of(13));
        assertThat(years.yearsBefore(day("2015-12-31"))).isEqualTo(OptionalInt.of(11));
        assertThat(years.yearsBefore(day("2016-06-30"))).isEmpty();
        assertThat(years.yearsBefore(day("2012-04-14"))).isEmpty();
        assertThat(years.preceding()).contains(day("2025-12-31"));
    }

    /**
     * s. 104(13.4)(a): the lifetime beneficiary dies June 30, 2026, so the year that began January 1 ends that day and
     * another runs to December 31.
     */
    @Test
    void theYearOfALifetimeBeneficiarysDeathIsTwo() {
        var deathYear = afterTheDeath("2026-06-30", "2026-06-30");
        assertThat(deathYear.preceding()).contains(day("2025-12-31"));
        assertThat(deathYear.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(1));
        assertThat(deathYear.yearsAfter(day("2026-12-31"))).isEqualTo(OptionalInt.of(1));

        var rest = afterTheDeath("2026-06-30", "2026-12-31");
        assertThat(rest.preceding()).contains(day("2026-06-30"));
        assertThat(rest.yearsBefore(day("2026-06-30"))).isEqualTo(OptionalInt.of(1));
        assertThat(rest.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(2));
        assertThat(rest.yearsBefore(day("2026-03-31"))).isEmpty();

        var next = afterTheDeath("2026-06-30", "2027-12-31");
        assertThat(next.preceding()).contains(day("2026-12-31"));
        assertThat(next.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(3));

        // A death on December 31 ends the calendar year it would have ended anyway.
        var onDecember31 = afterTheDeath("2026-12-31", "2027-12-31");
        assertThat(onDecember31.preceding()).contains(day("2026-12-31"));
        assertThat(onDecember31.yearsBefore(day("2025-12-31"))).isEqualTo(OptionalInt.of(2));
    }
}
