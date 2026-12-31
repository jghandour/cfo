package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A trust's taxation years about the one its return is for, each named by its last day: what a loss year or a minimum
 * tax carryover's year is, and how many of its taxation years lie between two of them (s. 111(1)(b) "the three taxation
 * years immediately following", s. 120.2(1)(a) "the 7 taxation years immediately preceding"). Two of them may end in
 * one calendar year, so neither is a count of calendar years.
 */
public sealed interface TrustTaxationYears {

    /** The last day of the taxation year the return is for. */
    LocalDate ends();

    /** Whether one of the trust's taxation years may end on {@code day}, as far as its facts say. */
    boolean mayEndOn(LocalDate day);

    /** How many of its taxation years end after {@code earlier}, up to {@code later}: both last days of its years. */
    int ending(LocalDate earlier, LocalDate later);

    /**
     * The last day of the taxation year immediately preceding the return's; none: the return's is the trust's first, as
     * far as its facts say.
     */
    Optional<LocalDate> preceding();

    /**
     * How many taxation years before the return's the one ending on {@code lastDay} is: 1 for the one immediately
     * preceding; none where it isn't an earlier taxation year of the trust's.
     */
    default OptionalInt yearsBefore(LocalDate lastDay) {
        return lastDay.isBefore(ends()) && mayEndOn(lastDay)
                ? OptionalInt.of(ending(lastDay, ends()))
                : OptionalInt.empty();
    }

    /**
     * How many taxation years after the return's the one ending on {@code lastDay} is: 1 for the one immediately
     * following; none where it isn't a later taxation year of the trust's.
     */
    default OptionalInt yearsAfter(LocalDate lastDay) {
        return lastDay.isAfter(ends()) && mayEndOn(lastDay)
                ? OptionalInt.of(ending(ends(), lastDay))
                : OptionalInt.empty();
    }

    /** {@link #yearsBefore} of a year validation has held to the trust's own. */
    default int getYearsBefore(LocalDate lastDay) {
        return yearsBefore(lastDay)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Not an earlier taxation year of the trust's: one ending " + lastDay));
    }

    /** A trust whose every taxation year is the calendar year (s. 249(1)(c)), the return's being {@code year}. */
    static TrustTaxationYears calendar(Year year) {
        return calendar(year, null);
    }

    /**
     * As {@link #calendar(Year)}, of a trust created on {@code created} where that is given: none of its years before.
     */
    static TrustTaxationYears calendar(Year year, @Nullable LocalDate created) {
        return CalendarYears.builder()
                .ends(TaxYear.calendar(year).end())
                .created(created)
                .build();
    }

    private static boolean existsOn(@Nullable LocalDate created, LocalDate day) {
        return created == null || !day.isBefore(created);
    }

    private static boolean isDecember31(LocalDate day) {
        return TaxYear.isTheCalendarYears(MonthDay.from(day));
    }

    /** How many calendar years end after {@code earlier}, up to {@code later}. */
    private static int calendarYearsEnding(LocalDate earlier, LocalDate later) {
        return lastCalendarYearEnded(later) - lastCalendarYearEnded(earlier);
    }

    private static int lastCalendarYearEnded(LocalDate by) {
        return isDecember31(by) ? by.getYear() : by.getYear() - 1;
    }

    /** The last December 31 before {@code day}. */
    private static LocalDate december31Before(LocalDate day) {
        return TaxYear.calendar(Year.from(day).minusYears(1)).end();
    }

    /**
     * s. 249(1)(c): every taxation year a calendar year, the first the one the trust was created in.
     *
     * @param created the day the trust was created; null where its facts don't say
     */
    @Builder(toBuilder = true)
    record CalendarYears(LocalDate ends, @Nullable LocalDate created) implements TrustTaxationYears {

        public CalendarYears {
            requireNonNull(ends);
        }

        @Override
        public boolean mayEndOn(LocalDate day) {
            return isDecember31(day) && existsOn(created, day);
        }

        @Override
        public Optional<LocalDate> preceding() {
            return Optional.of(december31Before(ends)).filter(day -> existsOn(created, day));
        }

        @Override
        public int ending(LocalDate earlier, LocalDate later) {
            return calendarYearsEnding(earlier, later);
        }
    }

    /**
     * A testamentary trust's whose first years were fiscal periods. An estate's from the death: while a graduated rate
     * estate, the periods its accounts are made up for (s. 249(1)(b)), each ending on the same day of the year (s.
     * 249(5): no change without the Minister's concurrence), the last of them when it stops being one (s.
     * 249(4.1)(a)(i): "the first time after 2015 at which the estate is not a graduated rate estate"); calendar years
     * from then (s. 249(4.1)(b), s. 249(1)(c)). Another testamentary trust's the same, its fiscal periods ending
     * "immediately after 2015" (s. 249(4.1)(a)(ii)).
     *
     * @param begins when its first taxation year begins at the earliest: an estate's the death
     * @param lastFiscalPeriodEnds the day its last fiscal period ends at the latest
     * @param accountsMadeUpTo a day one of its fiscal periods before the last ended on, where its facts name one (a
     *     loss year's, a carryover's); null where they name none, or more than one day of the year
     */
    @Builder(toBuilder = true)
    record FiscalPeriodsThenCalendarYears(
            LocalDate ends,
            LocalDate begins,
            LocalDate lastFiscalPeriodEnds,
            @Nullable LocalDate accountsMadeUpTo) implements TrustTaxationYears {

        public FiscalPeriodsThenCalendarYears {
            requireNonNull(ends);
            requireNonNull(begins);
            requireNonNull(lastFiscalPeriodEnds);
        }

        /**
         * Before the last fiscal period's last day, the one day of the year its accounts are made up to (s. 249(5)):
         * the day the return's year ends on where that is a fiscal period too, else the day its facts name or the
         * convention's ({@link #theYearBeforeTheLastByConvention}), else any day from its beginning, the return of a
         * later year not saying when the accounts were made up to. After it, December 31.
         */
        @Override
        public boolean mayEndOn(LocalDate day) {
            if (day.isBefore(begins)) {
                return false;
            }
            if (day.isAfter(lastFiscalPeriodEnds)) {
                return isDecember31(day);
            }
            if (!day.isBefore(lastFiscalPeriodEnds)) {
                return true;
            }
            if (ends.isBefore(lastFiscalPeriodEnds)) {
                return areOneDayOfTheYear(day, ends);
            }
            return accountsMadeUpTo == null
                    || areOneDayOfTheYear(day, accountsMadeUpTo)
                    || day.equals(theYearBeforeTheLastByConvention());
        }

        /**
         * The day that stands for the year before the last fiscal period where the return of that period names no
         * accounts' day: twelve months before its end, the earliest that year can have ended (s. 249(5): a period of at
         * most twelve months). What that return carries forward is keyed by it ({@link #preceding}), so a later
         * return takes it as that year whatever day the accounts are made up to: the count from it is the same, the
         * last fiscal period the first year after it either way.
         */
        private LocalDate theYearBeforeTheLastByConvention() {
            return lastFiscalPeriodEnds.minusYears(1);
        }

        /**
         * Of {@code days}, those that say what day the accounts are made up to: the ones among its fiscal periods
         * before the last, on the return's own day of the year where its year is a fiscal period too (one on another
         * day is none of the trust's years, whatever the rest say), and but for the convention's where it is not
         * ({@link #theYearBeforeTheLastByConvention}, which says nothing of the accounts' day).
         */
        public List<LocalDate> fiscalPeriodsAmong(Collection<LocalDate> days) {
            boolean aFiscalPeriods = ends.isBefore(lastFiscalPeriodEnds);
            return days.stream()
                    .filter(day -> !day.isBefore(begins)
                            && day.isBefore(lastFiscalPeriodEnds)
                            && (aFiscalPeriods
                                    ? areOneDayOfTheYear(day, ends)
                                    : !day.equals(theYearBeforeTheLastByConvention())))
                    .toList();
        }

        /**
         * Whether the days may all end fiscal periods of accounts made up to one day of the year (s. 249(5): "no change
         * in the time when that period ends" without the Minister's concurrence).
         */
        public static boolean endOnOneDayOfTheYear(Collection<LocalDate> days) {
            return days.stream().allMatch(day -> days.stream().allMatch(other -> areOneDayOfTheYear(day, other)));
        }

        /**
         * These years with the accounts' day the loss years and carryover years {@code named} say: none where they name
         * no fiscal period before the last, or name more than one day of the year, which says which day no better than
         * naming none; a leap year's February 28 before another, the one February day that tells the 28th from the
         * month's last.
         */
        public FiscalPeriodsThenCalendarYears withAccountsMadeUpToADayOf(Collection<LocalDate> named) {
            var periods = fiscalPeriodsAmong(named);
            if (!endOnOneDayOfTheYear(periods)) {
                return this;
            }
            return periods.stream()
                    .filter(FiscalPeriodsThenCalendarYears::isALeapYearsFebruary28)
                    .findFirst()
                    .or(() -> periods.stream().min(Comparator.naturalOrder()))
                    .map(day -> toBuilder().accountsMadeUpTo(day).build())
                    .orElse(this);
        }

        /**
         * After the last fiscal period, its last day or the December 31 before the return's year ends, whichever is
         * later; up to it, the last time before it the accounts' day came: the return's own day a year before, or,
         * where s. 249(4.1) cut the return's year short on the last fiscal period's day, the day its facts name; where
         * they name none, the convention's ({@link #theYearBeforeTheLastByConvention}: the year s. 249(4.1) cut
         * short began the day after the accounts' day, which the return doesn't give).
         */
        @Override
        public Optional<LocalDate> preceding() {
            LocalDate before;
            if (ends.isAfter(lastFiscalPeriodEnds)) {
                LocalDate december31 = december31Before(ends);
                before = lastFiscalPeriodEnds.isAfter(december31) ? lastFiscalPeriodEnds : december31;
            } else if (ends.equals(lastFiscalPeriodEnds) && accountsMadeUpTo == null) {
                before = theYearBeforeTheLastByConvention();
            } else {
                LocalDate thisYears = accountsDayIn(Year.from(ends));
                before = thisYears.isBefore(ends)
                        ? thisYears
                        : accountsDayIn(Year.from(ends).minusYears(1));
            }
            return Optional.of(before).filter(day -> !day.isBefore(begins));
        }

        @Override
        public int ending(LocalDate earlier, LocalDate later) {
            int years = 0;
            if (earlier.isBefore(lastFiscalPeriodEnds)) {
                boolean laterIsFixedFebruary28 = later.isBefore(lastFiscalPeriodEnds) && isALeapYearsFebruary28(later);
                // The years of twelve months after it, then the one s. 249(4.1) ends, a short one unless the accounts
                // are made up to that day.
                for (int n = 1; ; n++) {
                    LocalDate next =
                            fiscalPeriodEndIn(Year.from(earlier).plusYears(n), earlier, laterIsFixedFebruary28);
                    if (!next.isBefore(lastFiscalPeriodEnds) || next.isAfter(later)) {
                        break;
                    }
                    years++;
                }
                if (!later.isBefore(lastFiscalPeriodEnds)) {
                    years++;
                }
            }
            if (later.isAfter(lastFiscalPeriodEnds)) {
                years += calendarYearsEnding(
                        earlier.isAfter(lastFiscalPeriodEnds) ? earlier : lastFiscalPeriodEnds, later);
            }
            return years;
        }

        /**
         * The accounts' day in {@code year}, from the days the trust's facts give: the return's own where its year is a
         * fiscal period, and the one they name. The month's last day where those are their months' last (twelve months
         * from March 1 end on February's last day, the 29th in a leap year), but February 28 where one of them is a
         * leap year's: accounts made up to the 28th, a year of under twelve months after it (s. 249(5) caps the period,
         * it doesn't ask for the month's end).
         */
        private LocalDate accountsDayIn(Year year) {
            boolean aFiscalPeriods = ends.isBefore(lastFiscalPeriodEnds);
            return fiscalPeriodEndIn(year, aFiscalPeriods || accountsMadeUpTo == null ? ends : accountsMadeUpTo, false);
        }

        private LocalDate fiscalPeriodEndIn(Year year, LocalDate reference, boolean laterIsFixedFebruary28) {
            if (isACommonFebruarysLastDay(reference)
                    && (laterIsFixedFebruary28
                            || isALeapYearsFebruary28(reference)
                            || (ends.isBefore(lastFiscalPeriodEnds) && isALeapYearsFebruary28(ends))
                            || (accountsMadeUpTo != null && isALeapYearsFebruary28(accountsMadeUpTo)))) {
                return year.atMonth(Month.FEBRUARY).atDay(Month.FEBRUARY.minLength());
            }
            return TaxYear.sameDayIn(year, reference);
        }

        /**
         * Whether the two days may both end a fiscal period of accounts made up to one day of the year (s. 249(5)):
         * each the other's month and day, a month's last day another year's month's last (February 28 and February 29
         * of a leap year), or both February 28, of accounts made up to the 28th. A leap year's February 28 and a
         * February 29 are two days: no accounts end on both, so one year has one day.
         */
        private static boolean areOneDayOfTheYear(LocalDate day, LocalDate other) {
            return TaxYear.sameDayIn(Year.from(day), other).equals(day)
                    || (isACommonFebruarysLastDay(day) && isACommonFebruarysLastDay(other));
        }

        private static boolean isALeapYearsFebruary28(LocalDate day) {
            return day.isLeapYear() && isACommonFebruarysLastDay(day);
        }

        /** February 28, the last day of a common year's February, whatever the day's own year. */
        private static boolean isACommonFebruarysLastDay(LocalDate day) {
            return day.getMonth() == Month.FEBRUARY && day.getDayOfMonth() == Month.FEBRUARY.minLength();
        }
    }

    /**
     * An alter ego or joint trust's whose lifetime beneficiary has died: calendar years (s. 249(1)(c)) but the one that
     * held the death, which ended at the end of that day, a new one beginning after it (s. 104(13.4)(a)).
     *
     * @param lifetimeBeneficiaryDeath the death s. 104(4)(a) names
     * @param created the day the trust was created; null where its facts don't say
     */
    @Builder(toBuilder = true)
    record AfterALifetimeBeneficiarysDeath(
            LocalDate ends,
            LocalDate lifetimeBeneficiaryDeath,
            @Nullable LocalDate created) implements TrustTaxationYears {

        public AfterALifetimeBeneficiarysDeath {
            requireNonNull(ends);
            requireNonNull(lifetimeBeneficiaryDeath);
        }

        @Override
        public boolean mayEndOn(LocalDate day) {
            return (isDecember31(day) || day.equals(lifetimeBeneficiaryDeath)) && existsOn(created, day);
        }

        @Override
        public Optional<LocalDate> preceding() {
            LocalDate december31 = december31Before(ends);
            return Optional.of(
                            lifetimeBeneficiaryDeath.isAfter(december31) && lifetimeBeneficiaryDeath.isBefore(ends)
                                    ? lifetimeBeneficiaryDeath
                                    : december31)
                    .filter(day -> existsOn(created, day));
        }

        @Override
        public int ending(LocalDate earlier, LocalDate later) {
            boolean endedOnTheDeath = !isDecember31(lifetimeBeneficiaryDeath)
                    && lifetimeBeneficiaryDeath.isAfter(earlier)
                    && !lifetimeBeneficiaryDeath.isAfter(later);
            return calendarYearsEnding(earlier, later) + (endedOnTheDeath ? 1 : 0);
        }
    }
}
