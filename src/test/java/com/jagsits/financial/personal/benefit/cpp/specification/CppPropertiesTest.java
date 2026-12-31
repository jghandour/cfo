package com.jagsits.financial.personal.benefit.cpp.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CppPropertiesTest implements WithAssertions {

    /**
     * s. 46(1), 48, 48.1, 48.2: more earnings in a year never pay less at any start where the contributory period's
     * months and those s. 48(2)(a) names stay as they were. A family allowance recipient's year over the exemption is
     * in the period and at or under it out (s. 49(d)), and the months s. 48(2)(a) names are those below the average
     * "calculated without regard to subsections (3) and (4)", which a year's earnings move: a year's months come into
     * the period at less than what (3) and (4) leave, or a month no longer named stays in where it was deducted
     * ({@link #moreEarningsCanLowerThePensionThroughTheChildRearingAverage}). Where the disability pensions payable
     * stay as they were too: a year's contributions can bring one into pay (s. 44(2)(a)), whose months are then out of
     * the period with their earnings (s. 49(c), 12(1)(b)) and, after the 60th birthday, every month's earnings on that
     * pension's year's MPEA raised by prices (s. 51(1), B (a)). And where no division crosses s. 55.2(8)(a)'s
     * twice-basic-exemption threshold (which triggers a 50/50 split and can lower the contributor's earnings,
     * {@link #moreEarningsCanLowerThePensionThroughTheTwiceExemptionDivisionCliff}) or s. 46(2)'s former-disability
     * protection threshold.
     */
    @Property(tries = Tries.NORMAL)
    void moreEarningsNeverPayLess(
            @ForAll("cases") CppModel.Case c, @ForAll("contributoryAges") int age, @ForAll("moreEarnings") int more) {
        Year year = Year.of(c.birthDate().getYear() + age);
        var earnings = new TreeMap<>(c.earnings());
        earnings.merge(year, BigDecimal.valueOf(more), BigDecimal::add);
        var richer = c.toBuilder().earnings(earnings).build();
        assertNotLower(c, richer, CppEngine::estimate, Object::equals);
        assertNotLower(c, richer, CppModel::estimate, Object::equals);
    }

    /**
     * s. 49(d), 48(2)(a): 2029 is a family allowance recipient's year with no earnings, out of the contributory period.
     * The pension at 70 deducts the recipient's months below s. 48(1)'s average of 580 months, 2016's alone, just
     * under it. With $29,097 in 2029, over the exemption, its 12 months are in the period below the average, which they
     * lower under 2016's: s. 48(2)(a) names 2029's alone, 2016's stay in and the pension is lower, $4,667.36 against
     * $4,676.51.
     */
    @Test
    void moreEarningsCanLowerThePensionThroughTheChildRearingAverage() {
        int[][] given = {
            {2012, 3501}, {2014, 11130}, {2016, 23662}, {2017, 122220}, {2018, 38403}, {2020, 62226}, {2021, 67276},
            {2022, 22520}, {2023, 93357}, {2025, 186}, {2026, 127500}, {2028, 107100}, {2030, 2686}, {2031, 47073},
            {2032, 146200}, {2033, 99450}, {2034, 52593}, {2035, 114750}, {2036, 74600}, {2037, 153850}, {2039, 74600},
            {2040, 85850}, {2041, 153000}, {2042, 51623}, {2043, 27378}, {2044, 83544}, {2045, 2845}, {2046, 74600},
            {2047, 77720}, {2049, 74600}, {2050, 153000}, {2051, 46998}, {2052, 41403}, {2053, 76992}, {2054, 22828},
            {2055, 2846}
        };
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int[] each : given) {
            earnings.put(Year.of(each[0]), BigDecimal.valueOf(each[1]));
        }
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1990-11-13"))
                .earnings(earnings)
                .familyAllowance(List.of(
                        new CppModel.Months(YearMonth.parse("2027-07"), YearMonth.parse("2031-04")),
                        new CppModel.Months(YearMonth.parse("2015-10"), YearMonth.parse("2019-11"))))
                .inflationRate(new BigDecimal("-0.0042"))
                .asOfYear(Year.of(2029))
                .wagePath(CppModel.Growth.constant(new BigDecimal("0.0321")))
                .build();
        var more = new TreeMap<>(earnings);
        more.put(Year.of(2029), BigDecimal.valueOf(29_097));
        var richer = c.toBuilder().earnings(more).build();
        YearMonth at70 = YearMonth.parse("2060-12");
        assertThat(CppModel.childRearing(c, at70)).isEqualTo(new CppModel.ChildRearing(580, Map.of(Year.of(2016), 12)));
        assertThat(CppModel.childRearing(richer, at70))
                .isEqualTo(new CppModel.ChildRearing(592, Map.of(Year.of(2029), 12)));
        var before = CppEngine.estimate(c).get(70 - 60);
        var after = CppEngine.estimate(richer).get(70 - 60);
        assertThat(before.nominal()).isEqualByComparingTo("4676.51");
        assertThat(after.nominal()).isEqualByComparingTo("4667.36");
        assertThat(CppModel.estimate(c).get(70 - 60).nominal()).isEqualByComparingTo(before.nominal());
        assertThat(CppModel.estimate(richer).get(70 - 60).nominal()).isEqualByComparingTo(after.nominal());
    }

    /**
     * s. 55.2(8)(a): in a divided year where the spouse earned nothing, combined earnings of $6,500 in 2025 do not
     * exceed twice the basic exemption ($7,000), so no division occurs and Alex (born 1966-01-15, starting at 60 in
     * 2026-02, MPEA $69,180, F = 0.64, divisor 418) keeps all $6,500 ($3.77 base, $1.09 first additional, $3.11
     * nominal). Adding $600 pushes combined earnings to $7,100, exceeding $7,000 and triggering a 50/50 split to
     * $3,550 ($2.06 base, $0.60 first additional, $1.70 nominal).
     */
    @Test
    void moreEarningsCanLowerThePensionThroughTheTwiceExemptionDivisionCliff() {
        var division = new CppModel.Division(
                Year.of(2025),
                Year.of(2025),
                LocalDate.parse("1966-01-15"),
                Map.of(),
                null,
                List.of(),
                YearMonth.parse("2025-12"));
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1966-01-15"))
                .earnings(Map.of(Year.of(2025), BigDecimal.valueOf(6_500)))
                .divisions(List.of(division))
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .build();
        var richer = c.toBuilder()
                .earnings(Map.of(Year.of(2025), BigDecimal.valueOf(7_100)))
                .build();
        YearMonth at60 = YearMonth.parse("2026-02");
        assertThat(CppModel.divisionState(c, at60).baseDivided()).containsExactly(Set.of());
        assertThat(CppModel.divisionState(richer, at60).baseDivided()).containsExactly(Set.of(Year.of(2025)));
        var before = CppEngine.estimate(c).getFirst();
        var after = CppEngine.estimate(richer).getFirst();
        assertThat(before.nominal()).isEqualByComparingTo("3.11");
        assertThat(after.nominal()).isEqualByComparingTo("1.70");
        assertThat(CppModel.estimate(c).getFirst().nominal()).isEqualByComparingTo(before.nominal());
        assertThat(CppModel.estimate(richer).getFirst().nominal()).isEqualByComparingTo(after.nominal());
    }

    /**
     * s. 46(3.1), Regulations s. 78.3, 78.4: a later start, up to 70, never pays less a month, in real terms or
     * nominal: each year's 7.2% or 8.4% outweighs the year's months added to the contributory period, and after 65 they
     * drop out where lower (s. 48(3)). Only with prices and wages growing alike, as the law has it: a pension not yet
     * payable is on the MPEA of the year it becomes payable (s. 46(1), 42(1)), which follows wages (the YMPE, s. 18),
     * and only one in pay follows prices (the Pension Index, s. 43); prices of their own outrunning wages (a path's 8%
     * against -2%) so take more from a year's later start in real terms than the year's increase adds, a real loss the
     * Act allows, not a property of the estimate. Without a disability: a later start leaving a disability pension's
     * months after 60 in the period puts the pension on the MPEA of that pension's year raised by the Pension Index (s.
     * 51(1), B (a)), prices again. And without a division taking place from 60 on: a start before its
     * month is first paid on the record without it, the division changing the pension only from the month after (s.
     * 55.2(9), 46(4)), where a start after it is on the record as divided; a division that lowers the basic amount by
     * more than the later start's factor adds so pays less at the later start (born November 1977, a division of 2008
     * to 2032 taking place in December 2045: $1,149.59 a month first paid at 68, $1,149.57 at 69), the Act's, not a
     * property of the estimate.
     */
    @Property(tries = Tries.NORMAL, maxDiscardRatio = 20)
    void laterStartNeverPaysLess(@ForAll("cases") CppModel.Case c) {
        YearMonth earliest = CppModel.reaches(YearMonth.from(c.birthDate()), CppLaw.EARLIEST_AGE);
        Assume.that(c.pricePath() == null
                && c.wagePath() == null
                && c.disabilities().isEmpty()
                && c.divisions().stream()
                        .noneMatch(d -> d.tookPlace() != null && !d.tookPlace().isBefore(earliest)));
        for (var estimates : List.of(CppEngine.estimate(c), CppModel.estimate(c))) {
            for (int i = 1; i < estimates.size(); i++) {
                assertThat(estimates.get(i).real())
                        .as("real, start %d", 60 + i)
                        .isGreaterThanOrEqualTo(estimates.get(i - 1).real());
                assertThat(estimates.get(i).nominal())
                        .as("nominal, start %d", 60 + i)
                        .isGreaterThanOrEqualTo(estimates.get(i - 1).nominal());
            }
        }
    }

    /**
     * s. 49(d): a year with no earnings in which the contributor was a family allowance recipient is out of the
     * contributory period, and dropping months of nothing never lowers the average (s. 48(1): at least 120 months).
     * Making such a year child-rearing never pays less, at any start, where the months s. 48(2)(a) names stay as they
     * were (the average it compares with rises, so it can name a month that, deducted, leaves a lower one in after (3)
     * and (4)) and the disability pensions payable too: the year is out of a disability's contributory period as well
     * (s. 44(2)(b)(iv)), so its last six years reach one further back and can bring a pension into pay (s. 44(2)(a)),
     * which can lower the retirement pension ({@link #childRearingCanBringADisabilityPensionIntoPay}).
     */
    @Property(tries = Tries.NORMAL)
    void droppingAZeroYearNeverPaysLess(@ForAll("cases") CppModel.Case c, @ForAll("contributoryAges") int age) {
        Year year = Year.of(c.birthDate().getYear() + age);
        Assume.that(!c.earnings().containsKey(year)
                && c.familyAllowance().stream()
                        .noneMatch(m -> m.includes(year.atMonth(1)) || m.includes(year.atMonth(12))));
        var childRearing = new ArrayList<>(c.familyAllowance());
        childRearing.add(new CppModel.Months(year.atMonth(1), year.atMonth(12)));
        var dropped = c.toBuilder().familyAllowance(childRearing).build();
        assertNotLower(c, dropped, CppEngine::estimate, (was, is) -> was.named().equals(is.named()));
        assertNotLower(c, dropped, CppModel::estimate, (was, is) -> was.named().equals(is.named()));
    }

    /**
     * s. 44(2)(b)(iv), (2)(a)(i.1), 49(c), 51(1) B (a): 2056, a year with no earnings, made child-rearing is out of the
     * contributory period of the disability deemed in May 2057, whose last six years are then 2051 to 2055 and 2057:
     * three with contributions of the 25 needed, so its pension is payable from September 2057 (s. 69) to the month
     * before the retirement pension at 64. Its months after the 60th birthday put every month's earnings on 2057's MPEA
     * raised by the Pension Index to 2059 (s. 51(1), B (a)), which with wages outrunning prices is less than 2059's:
     * the pension at 64 is lower. Without 2056 child-rearing the last six are 2052 to 2057, two with contributions, and
     * no disability pension is payable.
     */
    @Test
    void childRearingCanBringADisabilityPensionIntoPay() {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 2013; y <= 2052; y++) {
            earnings.put(Year.of(y), BigDecimal.valueOf(200_000));
        }
        earnings.put(Year.of(2055), BigDecimal.valueOf(200_000));
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1995-03-02"))
                .earnings(earnings)
                .disabilities(List.of(CppModel.Disabled.of(YearMonth.parse("2057-05"), null)))
                .inflationRate(new BigDecimal("0.0211"))
                .asOfYear(Year.of(2035))
                .wagePath(CppModel.Growth.constant(new BigDecimal("0.0592")))
                .build();
        var dropped = c.toBuilder()
                .familyAllowance(List.of(new CppModel.Months(YearMonth.parse("2056-01"), YearMonth.parse("2056-12"))))
                .build();
        YearMonth at64 = YearMonth.parse("2059-04");
        assertThat(runs(c, at64)).isEmpty();
        assertThat(runs(dropped, at64))
                .containsExactly(new CppModel.Run(
                        YearMonth.parse("2057-05"),
                        YearMonth.parse("2057-05"),
                        YearMonth.parse("2057-09"),
                        YearMonth.parse("2059-03")));
        var before = CppEngine.estimate(c).get(64 - 60);
        var after = CppEngine.estimate(dropped).get(64 - 60);
        assertThat(after.nominal()).isLessThan(before.nominal());
        assertThat(CppModel.estimate(c).get(64 - 60).nominal()).isEqualByComparingTo(before.nominal());
        assertThat(CppModel.estimate(dropped).get(64 - 60).nominal()).isEqualByComparingTo(after.nominal());
    }

    /**
     * s. 2(2): an age is reached at the beginning of the month after the birthday's month, so two born in the same
     * month get the same pension at each start.
     */
    @Property(tries = Tries.NORMAL)
    void dayOfBirthWithinTheMonthChangesNothing(@ForAll("cases") CppModel.Case c, @ForAll("daysOfAnyMonth") int day) {
        Assume.that(c.birthDate().getDayOfMonth() != 29 || c.birthDate().getMonthValue() != 2);
        var other = c.toBuilder().birthDate(c.birthDate().withDayOfMonth(day)).build();
        assertThat(CppEngine.estimate(other)).isEqualTo(CppEngine.estimate(c));
    }

    /**
     * Without future earnings, which begin the year after the last one given (FutureEarnings): a year's earnings added
     * after the record would move them.
     */
    @SuppressWarnings("unused")
    @Provide
    Arbitrary<Integer> contributoryAges() {
        return Arbitraries.integers().between(18, 69);
    }

    @SuppressWarnings("unused")
    @Provide
    Arbitrary<Integer> daysOfAnyMonth() {
        return Arbitraries.integers().between(1, 28);
    }

    @SuppressWarnings("unused")
    @Provide
    Arbitrary<Integer> moreEarnings() {
        return Arbitraries.integers().between(1, 100_000);
    }

    @SuppressWarnings("unused")
    @Provide
    Arbitrary<CppModel.Case> cases() {
        return CppModelComparisonTest.cases()
                .map(c -> c.toBuilder().future(null).build());
    }

    /**
     * At each start whose disability pensions payable, division triggers, and child-rearing months {@code alike} are
     * the same for both cases (the starts where they differ left out), the second's pension is at least the first's.
     */
    private void assertNotLower(
            CppModel.Case before,
            CppModel.Case after,
            Function<CppModel.Case, List<CppModel.Estimate>> estimate,
            BiPredicate<CppModel.ChildRearing, CppModel.ChildRearing> alike) {
        var was = estimate.apply(before);
        var is = estimate.apply(after);
        for (int i = 0; i < was.size(); i++) {
            YearMonth first = YearMonth.from(was.get(i).firstPayment());
            if (runs(before, first).equals(runs(after, first))
                    && CppModel.divisionState(before, first).equals(CppModel.divisionState(after, first))
                    && alike.test(CppModel.childRearing(before, first), CppModel.childRearing(after, first))) {
                assertThat(is.get(i).nominal())
                        .as("start %d", was.get(i).startAge())
                        .isGreaterThanOrEqualTo(was.get(i).nominal());
            }
        }
    }

    /** The disability pensions payable before a retirement pension first paid in {@code firstPayment}. */
    private static List<CppModel.Run> runs(CppModel.Case c, YearMonth firstPayment) {
        return CppModel.payable(c, CppModel.Wages.of(c), firstPayment, null).runs();
    }
}
