package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The months a person contributes to the CPP in, whole months (CPP Act ss. 12(1), 12(1.1), 17, 19): from the first of
 * the month after their 18th birthday until the first of the month after their 70th, after their death, or after the
 * month an election to stop (CPT30) is made in, whichever is first; from the month after an earlier year's election is
 * revoked in. The CPP's rule, kept with the contribution tables that give its ages (payroll, which both sides share,
 * can't use the CPP calculator's package).
 *
 * @param until                the first day it no longer covers
 * @param untilWithoutDeath    the first day it no longer covers for self-employed earnings proration (CPP Act s. 13(1)(a)
 *                             does not prorate earnings for death, unlike ss. 17(a), 17.1(a), 19(a)); defaults to
 *                             {@code until}
 * @param electedToStop        the month an election to stop is made in, where it ends the period; null when 70 or a
 *                             death ends it, or ends it first
 * @param revoked              the month an election made in an earlier year is revoked in, the period resuming from
 *                             the next (s. 12(1.1)(c)) or from it (s. 13(1.1)(e)); null when none is
 * @param excludedByDisability the months between that are excluded from the contributory period by reason of
 *                             disability (s. 12(1)(b)): none of their salary and wages is contributory, and the
 *                             year's maximums and basic exemption are prorated by the months left (ss. 17, 17.1, 19)
 */
@Builder(toBuilder = true)
public record ContributoryPeriod(
        LocalDate from,
        LocalDate until,
        @Nullable LocalDate untilWithoutDeath,
        @Nullable YearMonth electedToStop,
        @Nullable YearMonth revoked,
        Set<YearMonth> excludedByDisability) {

    public ContributoryPeriod {
        requireNonNull(from);
        requireNonNull(until);
        untilWithoutDeath = untilWithoutDeath == null ? until : untilWithoutDeath;
        excludedByDisability = Set.copyOf(excludedByDisability);
    }

    public static ContributoryPeriodBuilder builder() {
        return new ContributoryPeriodBuilder().excludedByDisability(Set.of());
    }

    /** By the birth date alone: from the month after the start age's birthday to the month of the end age's. */
    @FormLine(form = Form.T1_SCHEDULE_8, line = "Part 2 (a)", name = "Turned 18 years of age")
    @FormLine(form = Form.T1_SCHEDULE_8, line = "Part 2 (f)", name = "Turned 70 years of age")
    @FormLine(form = Form.T1_SCHEDULE_8, line = "Part 2 (g)", name = "70 years of age or older for all of the year")
    public static ContributoryPeriod of(LocalDate birth, ContributionTables.Cpp ages) {
        return builder()
                .from(monthAfter(birth.plusYears(ages.getContributionStartAge())))
                .until(monthAfter(birth.plusYears(ages.getContributionEndAge())))
                .build();
    }

    /**
     * The months of a year a pay request gives: {@code months} from {@code first} (1 for January), cut by an election
     * as {@link #electedToStopIn} cuts it.
     */
    static ContributoryPeriod inYear(Year year, int first, int months) {
        LocalDate from = year.atMonth(1).plusMonths(first - 1L).atDay(1);
        return builder().from(from).until(from.plusMonths(months)).build();
    }

    /** Ended by the death, from the month after it (self-employed earnings are not prorated for death, s. 13(1)(a)). */
    @FormLine(form = Form.T1_SCHEDULE_8, line = "Part 2 (h)", name = "Individual died in the year")
    public ContributoryPeriod endedBy(LocalDate death) {
        LocalDate after = monthAfter(death);
        return after.isBefore(until)
                ? toBuilder().until(after).untilWithoutDeath(untilWithoutDeath).build()
                : this;
    }

    /** Ended by a CPT30 election to stop made in {@code made}, from the next month (s. 12(1.1)(b)). */
    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "Part 2 (c)",
            name = "Elected to stop paying CPP contributions in the year")
    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "Part 2 (d)",
            name = "Elected to stop paying CPP contributions in a previous year")
    public ContributoryPeriod electedToStopIn(YearMonth made) {
        LocalDate stop = made.plusMonths(1).atDay(1);
        LocalDate baseWithoutDeath = requireNonNull(untilWithoutDeath);
        return toBuilder()
                .until(stop.isBefore(until) ? stop : until)
                .untilWithoutDeath(stop.isBefore(baseWithoutDeath) ? stop : baseWithoutDeath)
                .electedToStop(made)
                .build();
    }

    /**
     * Ended by a Schedule 8 self-employed election to stop (s. 13(1)(b), for a year with no pensionable employment
     * income): deemed made on the first day of {@code made} (s. 13(1.1)(e)).
     */
    public ContributoryPeriod selfEmployedElectedToStopIn(YearMonth made) {
        LocalDate stop = made.atDay(1);
        LocalDate baseWithoutDeath = requireNonNull(untilWithoutDeath);
        return toBuilder()
                .until(stop.isBefore(until) ? stop : until)
                .untilWithoutDeath(stop.isBefore(baseWithoutDeath) ? stop : baseWithoutDeath)
                .electedToStop(made)
                .build();
    }

    /** Resumed by the CPT30 revocation in {@code revoked} of an election made in an earlier year, from the next month. */
    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "Part 2 (e)",
            name = "Revoked a prior election to stop paying CPP contributions")
    public ContributoryPeriod revokedIn(YearMonth revoked) {
        LocalDate resumed = revoked.plusMonths(1).atDay(1);
        return toBuilder()
                .from(resumed.isAfter(from) ? resumed : from)
                .revoked(revoked)
                .build();
    }

    /**
     * Resumed by a Schedule 8 revocation in {@code revoked} of a self-employed election made in an earlier year: deemed
     * revoked on the first day of {@code revoked} (s. 13(1)(c), (1.1)(e)), so {@code revoked} itself is contributory.
     */
    public ContributoryPeriod selfEmployedRevokedIn(YearMonth revoked) {
        LocalDate resumed = revoked.atDay(1);
        return toBuilder()
                .from(resumed.isAfter(from) ? resumed : from)
                .revoked(revoked)
                .build();
    }

    /** With the months of {@code year} a disability excludes (CPP Act s. 12(1)(b)). */
    public ContributoryPeriod excludedByDisabilityIn(Year year, Set<Integer> months) {
        if (months.isEmpty()) {
            return this;
        }
        var excluded = months.stream().map(year::atMonth).collect(Collectors.toSet());
        excluded.addAll(excludedByDisability);
        return toBuilder().excludedByDisability(excluded).build();
    }

    public Optional<YearMonth> findElectedToStop() {
        return Optional.ofNullable(electedToStop);
    }

    public Optional<Integer> findElectedToStop(Year year) {
        return findElectedToStop()
                .filter(month -> Year.from(month).equals(year))
                .map(YearMonth::getMonthValue);
    }

    public Optional<YearMonth> findRevoked() {
        return Optional.ofNullable(revoked);
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(from) && date.isBefore(until) && !excludedByDisability.contains(YearMonth.from(date));
    }

    public boolean coversAnyOf(Year year) {
        return from.isBefore(year.plusYears(1).atDay(1)) && until.isAfter(year.atDay(1));
    }

    /**
     * The months the year's maximums and basic exemption are prorated by (T4127's PM): those it covers, but in the year
     * an election ends it, those before the month it's made in (s. 17(b), 17.1(b), 19(b)); either way less the months a
     * disability excludes (s. 17(a)'s months after a disability pension ceases or before the period ends by reason of
     * it, (b)'s "minus the number of months that are excluded"). In the year an election is revoked, those after the
     * month it's revoked in less those after 70 or a death (s. 17(c), 17.1(c), 19(c)), which subtract no disability's.
     */
    @FormLine(form = Form.T1_SCHEDULE_8, line = "A", name = "Number of months that CPP applied")
    public int maximumMonths(Year year) {
        if (findRevoked().filter(month -> Year.from(month).equals(year)).isPresent()) {
            return monthsBetween(year, from, until);
        }
        int months = months(year);
        return findElectedToStop()
                .filter(month -> Year.from(month).equals(year))
                .map(month -> Math.min(months, monthsBefore(year, month.atDay(1))))
                .orElse(months);
    }

    public Factor factor(Year year) {
        return Factor.of(maximumMonths(year)).dividedBy(Factor.of(12));
    }

    /**
     * The months self-employed earnings are prorated by (CPP Act s. 13(1), (2)): turning 18 or 70 and disability (a),
     * election to exclude (b) or CPT30 (d) less disabled months, revocation (c) or (e) less months after 70, and zero
     * in years after an unrevoked election (2). Unlike {@link #maximumMonths}, death does not prorate earnings.
     */
    public int selfEmployedMonths(Year year) {
        LocalDate end = requireNonNull(untilWithoutDeath);
        if (findRevoked().filter(month -> Year.from(month).equals(year)).isPresent()) {
            return monthsBetween(year, from, end);
        }
        int months = monthsBefore(year, end);
        return findElectedToStop()
                .filter(month -> Year.from(month).equals(year))
                .map(month -> Math.min(months, monthsBefore(year, month.atDay(1))))
                .orElse(months);
    }

    public Factor selfEmployedFactor(Year year) {
        return Factor.of(selfEmployedMonths(year)).dividedBy(Factor.of(12));
    }

    public int months(Year year) {
        return monthsBefore(year, until);
    }

    /**
     * The months of the year from the first it no longer covers: the greater of those an election has effect for and
     * those after 70 or a death, whichever ends it first (s. 19(d)(i)(B)).
     */
    public int monthsAfter(Year year) {
        return monthsBetween(year, until, year.plusYears(1).atDay(1));
    }

    /** The months it covers in the year before {@code end}. */
    private int monthsBefore(Year year, LocalDate end) {
        LocalDate start = from.isAfter(year.atDay(1)) ? from : year.atDay(1);
        LocalDate yearEnd = year.plusYears(1).atDay(1);
        LocalDate stop = end.isBefore(yearEnd) ? end : yearEnd;
        if (!stop.isAfter(start)) {
            return 0;
        }
        long excluded = excludedByDisability.stream()
                .map(month -> month.atDay(1))
                .filter(first -> !first.isBefore(start) && first.isBefore(stop))
                .count();
        return (int) (ChronoUnit.MONTHS.between(start, stop) - excluded);
    }

    /** The whole months of the year from {@code start} to {@code end}, each a month's first day. */
    private static int monthsBetween(Year year, LocalDate start, LocalDate end) {
        LocalDate first = start.isAfter(year.atDay(1)) ? start : year.atDay(1);
        LocalDate yearEnd = year.plusYears(1).atDay(1);
        LocalDate stop = end.isBefore(yearEnd) ? end : yearEnd;
        return stop.isAfter(first) ? (int) ChronoUnit.MONTHS.between(first, stop) : 0;
    }

    private static LocalDate monthAfter(LocalDate date) {
        return YearMonth.from(date).plusMonths(1).atDay(1);
    }
}
