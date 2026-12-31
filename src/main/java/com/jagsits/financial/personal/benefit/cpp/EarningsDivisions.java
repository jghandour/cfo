package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.prorate;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * s. 55, 55.1, 55.2: for each year of a division, each part's unadjusted pensionable earnings of the two added and
 * divided equally (s. 55(4), 55.2(5) to (5.2)), but for the months s. 55(6) and 55.2(8) to (8.2) leave out: before
 * either reached 18 or from either reaching 70, while either was a beneficiary of a retirement pension, and (the base
 * only) excluded from either's contributory period by reason of disability; and none of the base or first additional
 * for a year their totals are at most twice the basic exemption. A year a division reaches in part divides the share
 * of each one's unadjusted earnings its months are of the months they were earned in.
 */
@RequiredArgsConstructor
final class EarningsDivisions {

    private final LocalDate birth;
    private final CppEarningsRecord record;
    private final Predicate<YearMonth> disabled;
    private final CppTables tables;
    private final InflationIndex growth;

    /** s. 53, 53.1, 53.2: exact unadjusted pensionable earnings in dollars. */
    @Builder(toBuilder = true)
    record Parts(Ratio base, Ratio first, Ratio second) {

        Parts {
            requireNonNull(base);
            requireNonNull(first);
            requireNonNull(second);
        }
    }

    Parts divide(Year year, YearMonth start, YearMonth end, int counted, Parts own) {
        var parts = own;
        for (var division : record.getDivisions()) {
            if (!year.isBefore(division.getFrom()) && !year.isAfter(division.getTo())) {
                parts = divide(division, year, start, end, counted, parts);
            }
        }
        return parts;
    }

    boolean dividesBase(Year year, YearMonth start, YearMonth end) {
        return record.getDivisions().stream()
                .filter(d -> !year.isBefore(d.getFrom()) && !year.isAfter(d.getTo()))
                .anyMatch(d -> divisibleMonths(d, year, start, end, true) > 0);
    }

    private Parts divide(
            CppEarningsRecord.EarningsDivision division,
            Year year,
            YearMonth start,
            YearMonth end,
            int counted,
            Parts own) {
        int spouseMonths = spouseMonths(division, year);
        var spouse = spouseParts(division, year, spouseMonths);
        Ratio twiceExemption =
                Ratio.inDollars(tables.basicExemption(year, growth).times(2));
        int baseMonths = divisibleMonths(division, year, start, end, true);
        int additionalMonths = divisibleMonths(division, year, start, end, false);
        return Parts.builder()
                .base(
                        own.base().plus(spouse.base()).compareTo(twiceExemption) > 0
                                ? divided(own.base(), counted, spouse.base(), spouseMonths, baseMonths)
                                : own.base())
                .first(
                        own.first().plus(spouse.first()).compareTo(twiceExemption) > 0
                                ? divided(own.first(), counted, spouse.first(), spouseMonths, additionalMonths)
                                : own.first())
                .second(divided(own.second(), counted, spouse.second(), spouseMonths, additionalMonths))
                .build();
    }

    private static Ratio divided(Ratio own, int ownMonths, Ratio spouse, int spouseMonths, int months) {
        if (months == 0) {
            return own;
        }
        Ratio ownShare = share(own, ownMonths, months);
        Ratio pooled = ownShare.plus(share(spouse, spouseMonths, months));
        return own.minus(ownShare).plus(pooled.dividedBy(2));
    }

    private static Ratio share(Ratio earned, int earnedMonths, int months) {
        if (earnedMonths == 0) {
            return Ratio.ZERO;
        }
        return months >= earnedMonths ? earned : earned.times(months).dividedBy(earnedMonths);
    }

    /** s. 53, 53.1, 53.2. */
    private Parts spouseParts(CppEarningsRecord.EarningsDivision division, Year year, int months) {
        Money earnings = months == 0 ? Money.ZERO : division.getSpouseEarnings().getOrDefault(year, Money.ZERO);
        Ratio earningsDollars = Ratio.inDollars(earnings);
        Ratio maximum = prorate(tables.ympe(year, growth), months);
        Ratio base = months == 0 || earningsDollars.compareTo(prorate(tables.basicExemption(year, growth), months)) <= 0
                ? Ratio.ZERO
                : earningsDollars.min(maximum);
        @Nullable Money yampe = tables.yampe(year, growth);
        Ratio second = yampe == null
                ? Ratio.ZERO
                : earningsDollars.min(prorate(yampe, months)).minus(maximum).atLeastZero();
        return Parts.builder().base(base).first(base).second(second).build();
    }

    /** s. 53(2), 53.1(2), 53.2(2), 55.2(8)(c): months 18 to 70 before retirement pension start and not disabled. */
    private int spouseMonths(CppEarningsRecord.EarningsDivision division, Year year) {
        LocalDate spouseBirth = division.getSpouseBirthDate();
        return count(
                year,
                month -> withinAges(spouseBirth, month)
                        && division.findSpouseRetirementPensionFrom()
                                .filter(from -> !month.isBefore(from))
                                .isEmpty()
                        && !division.spouseExcludedByDisability(month));
    }

    /**
     * The months of the year divided: both 18 and neither 70 (s. 55.2(8)(b): an age reached the month after the
     * birthday's, s. 2(2)), neither a beneficiary of a retirement pension ((c): the contributor's own period, which
     * ends before theirs starts; the spouse's before theirs), and for the base none excluded from either's contributory
     * period by reason of disability ((d); s. 55.2(8.1), (8.2) have none).
     */
    private int divisibleMonths(
            CppEarningsRecord.EarningsDivision division, Year year, YearMonth start, YearMonth end, boolean base) {
        LocalDate spouse = division.getSpouseBirthDate();
        return count(
                year,
                month -> !month.isBefore(start)
                        && !month.isAfter(end)
                        && withinAges(birth, month)
                        && withinAges(spouse, month)
                        && division.findSpouseRetirementPensionFrom()
                                .filter(from -> !month.isBefore(from))
                                .isEmpty()
                        && (!base || (!disabled.test(month) && !division.spouseExcludedByDisability(month))));
    }

    private boolean withinAges(LocalDate personBirth, YearMonth month) {
        YearMonth reached18 = YearMonth.from(
                        personBirth.plusYears(tables.calculation().getContributoryPeriodStartAge()))
                .plusMonths(1);
        YearMonth reached70 =
                YearMonth.from(personBirth.plusYears(tables.latestAge())).plusMonths(1);
        return !month.isBefore(reached18) && month.isBefore(reached70);
    }

    private static int count(Year year, Predicate<YearMonth> included) {
        int months = 0;
        for (int m = 1; m <= 12; m++) {
            if (included.test(year.atMonth(m))) {
                months++;
            }
        }
        return months;
    }
}
