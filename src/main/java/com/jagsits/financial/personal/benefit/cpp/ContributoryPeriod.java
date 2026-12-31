package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.PayrollDeductions;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.FamilyAllowanceMonths;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The contributory period (s. 49; s. 49.1 and 49.2 for the additional pensions, the same months from 2019 and
 * 2024, none excluded) and each year's unadjusted pensionable earnings in it as a share of the YMPE (s. 53, 51(1)), a
 * year's months split into those before and after 65 (s. 48(3)), a family allowance recipient's (s. 48(2), 49(d)) and
 * those excluded by reason of disability (s. 49(c)).
 *
 * @param familyAllowance each child's months as a family allowance recipient, the additional parts' attributions'
 *                        (s. 53.3, 53.4)
 * @param disabilities    each disability, by the month deemed disabled, the additional parts' values (s. 51.1, 51.2)
 */
@Builder(toBuilder = true)
record ContributoryPeriod(
        YearMonth start,
        YearMonth end,
        List<Segment> segments,
        List<FamilyAllowanceMonths> familyAllowance,
        List<DisabilityExclusion> disabilities) {

    private static final int MONTHS_IN_YEAR = 12;

    ContributoryPeriod {
        requireNonNull(start);
        requireNonNull(end);
        segments = List.copyOf(segments);
        familyAllowance = List.copyOf(familyAllowance);
        disabilities = disabilities.stream()
                .sorted(comparing(DisabilityExclusion::from))
                .toList();
    }

    /**
     * Part of a year in the contributory period: its months of one kind.
     *
     * @param ympe                the year's YMPE prorated by its months in the period
     * @param ratio               the year's base unadjusted pensionable earnings ÷ its maximum pensionable earnings (s.
     *                            53(1), 17: the YMPE prorated by its months not excluded), each such month's share
     * @param additionalRatio     the year's first additional unadjusted pensionable earnings (s. 53.1(1), the same
     *                            least) ÷ the YMPE prorated by its months in the period, each month's (s. 52.1(1))
     * @param secondRatio         its second additional unadjusted pensionable earnings (s. 53.2(1)) ÷ the same
     * @param atOrUnderExemption  whether the base unadjusted pensionable earnings are at or under s. 19's basic
     *                            exemption: a family allowance recipient's months then are out of the period (s. 49(d))
     * @param childRearing        months a family allowance recipient
     * @param disability          months excluded by reason of disability (s. 49(c))
     */
    @Builder(toBuilder = true)
    record Segment(
            Year year,
            int months,
            Money earnings,
            Money ympe,
            Ratio ratio,
            Ratio additionalRatio,
            Ratio secondRatio,
            boolean atOrUnderExemption,
            boolean after65,
            boolean childRearing,
            boolean disability) {

        Segment {
            requireNonNull(year);
            requireNonNull(earnings);
            requireNonNull(ympe);
            requireNonNull(ratio);
            requireNonNull(additionalRatio);
            requireNonNull(secondRatio);
        }
    }

    @Builder(toBuilder = true)
    private record Kind(boolean after65, boolean childRearing, boolean disability) {}

    @Builder(toBuilder = true)
    record Inputs(
            LocalDate birth,
            CppEarningsRecord record,

            @SharedMutable("transient read-once parameter record")
            List<DisabilityExclusion> disabilities,

            YearMonth end,
            YearMonth contributing,
            @Nullable YearMonth electedToStop,
            @Nullable YearMonth death,
            @Nullable YearMonth firstPayment) {

        Inputs {
            requireNonNull(birth);
            requireNonNull(record);
            requireNonNull(disabilities);
            requireNonNull(end);
            requireNonNull(contributing);
        }
    }

    @Builder(toBuilder = true)
    record SelfEmployedYear(
            LocalDate birth,
            Year year,
            Money empEarnings,
            Money seRaw,
            Money totalEarnings,
            int counted,
            Ratio maximum,
            Ratio exemption,
            @Nullable YearMonth electedToStop,
            @Nullable YearMonth death,
            @Nullable YearMonth firstPayment,
            Predicate<YearMonth> disabled) {

        SelfEmployedYear {
            requireNonNull(birth);
            requireNonNull(year);
            requireNonNull(empEarnings);
            requireNonNull(seRaw);
            requireNonNull(totalEarnings);
            requireNonNull(maximum);
            requireNonNull(exemption);
            requireNonNull(disabled);
        }
    }

    /**
     * From the month after the 18th birthday (not before 1966) to {@code inputs.end()}, less the months
     * {@code inputs.disabilities()} exclude; second additional contributions are made to
     * {@code inputs.contributing()}, the 70th birthday's month or the month of death (s. 8(1.2), 17, 17.1), the
     * pension's start not prorating their maximums.
     */
    static ContributoryPeriod of(
            Inputs inputs, CppTables tables, PayrollDeductionCalculator deductions, InflationIndex growth) {
        Predicate<YearMonth> disabled = month -> excluded(inputs.disabilities(), month);
        var divisions = new EarningsDivisions(inputs.birth(), inputs.record(), disabled, tables, growth);
        return new PeriodCalculator(inputs, tables, deductions, growth, disabled, divisions).calculate();
    }

    @RequiredArgsConstructor
    private static final class PeriodCalculator {

        private final Inputs inputs;
        private final CppTables tables;
        private final PayrollDeductionCalculator deductions;
        private final InflationIndex growth;
        private final Predicate<YearMonth> disabled;
        private final EarningsDivisions divisions;

        ContributoryPeriod calculate() {
            YearMonth start = start(inputs.birth(), tables);
            YearMonth month65 = YearMonth.from(inputs.birth().plusYears(tables.standardAge()));
            var segments = new ArrayList<Segment>();
            for (Year year = Year.from(start); !year.isAfter(Year.from(inputs.end())); year = year.plusYears(1)) {
                YearMonth from = max(start, year.atMonth(1));
                YearMonth to = min(inputs.end(), year.atMonth(12));
                var kinds = new LinkedHashMap<Kind, Integer>();
                for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
                    boolean disability = excluded(inputs.disabilities(), month);
                    kinds.merge(
                            Kind.builder()
                                    .after65(month.isAfter(month65))
                                    .childRearing(!disability && recipient(inputs.record(), month))
                                    .disability(disability)
                                    .build(),
                            1,
                            Integer::sum);
                }
                if (kinds.isEmpty()) {
                    continue;
                }
                int months = months(from, to);
                int counted = months
                        - kinds.entrySet().stream()
                                .filter(k -> k.getKey().disability())
                                .mapToInt(Map.Entry::getValue)
                                .sum();
                int contributory =
                        notExcluded(inputs.disabilities(), from, min(inputs.contributing(), year.atMonth(12)));
                var inPeriod = yearInPeriod(year, from, to, months, counted, contributory);
                kinds.entrySet().stream()
                        .sorted(comparing((Map.Entry<Kind, Integer> k) ->
                                        k.getKey().after65())
                                .thenComparing(k -> k.getKey().disability())
                                .thenComparing(k -> k.getKey().childRearing()))
                        .forEach(k -> segments.add(inPeriod.months(k.getValue())
                                .after65(k.getKey().after65())
                                .childRearing(k.getKey().childRearing())
                                .disability(k.getKey().disability())
                                .build()));
            }
            return ContributoryPeriod.builder()
                    .start(start)
                    .end(inputs.end())
                    .segments(segments)
                    .familyAllowance(inputs.record().getFamilyAllowanceMonths())
                    .disabilities(inputs.disabilities())
                    .build();
        }

        private Segment.SegmentBuilder yearInPeriod(
                Year year, YearMonth from, YearMonth to, int months, int counted, int contributory) {
            // s. 12(1)(b): no income in a month excluded by reason of disability is contributory salary and wages: none
            // in a year all excluded; the record's for a year in part are its other months'.
            Money empEarnings = counted == 0 ? Money.ZERO : inputs.record().earningsIn(year, disabled);
            Money seRaw = inputs.record().selfEmployedEarningsIn(year);
            int seMonths = seRaw.isPositive()
                    ? selfEmployedMonths(inputs.birth(), year, inputs.electedToStop(), disabled, tables)
                    : 0;
            Money seContributory = seMonths == 0 ? Money.ZERO : prorateCents(seRaw, seMonths);
            Money earnings = empEarnings.plus(seContributory);
            Money ympe = tables.ympe(year, growth);
            // The contributor's maximum and basic exemption, prorated by the months not excluded: for the years of 18,
            // 70, death and a disability's start or end (s. 17(a), 19(a)) and, before the pension, for the year it
            // starts (s. 17(b), 19(d), its increase only where the earnings pass the prorated YMPE, which the base
            // unadjusted earnings then reach anyway; s. 53(2)).
            Ratio maximum = prorate(ympe, counted);
            Ratio exemption = prorate(tables.basicExemption(year, growth), counted);
            Ratio baseUpe;
            Ratio firstUpe;
            Ratio second;
            if (counted > 0 && seContributory.isPositive() && !year.isBefore(tables.firstContributionYear())) {
                var seParts = selfEmployedUnadjusted(
                        SelfEmployedYear.builder()
                                .birth(inputs.birth())
                                .year(year)
                                .empEarnings(empEarnings)
                                .seRaw(seRaw)
                                .totalEarnings(earnings)
                                .counted(counted)
                                .maximum(maximum)
                                .exemption(exemption)
                                .electedToStop(inputs.electedToStop())
                                .death(inputs.death())
                                .firstPayment(inputs.firstPayment())
                                .disabled(disabled)
                                .build(),
                        tables,
                        deductions,
                        growth);
                baseUpe = seParts.base();
                firstUpe = seParts.first();
                second = seParts.second();
            } else {
                baseUpe = unadjustedPensionableEarnings(earnings, maximum, exemption);
                firstUpe = baseUpe;
                second = secondUnadjustedPensionableEarnings(earnings, maximum, year, counted, contributory);
            }
            var parts = divisions.divide(
                    year,
                    from,
                    to,
                    counted,
                    EarningsDivisions.Parts.builder()
                            .base(baseUpe)
                            .first(firstUpe)
                            .second(second)
                            .build());
            Ratio inPeriod = prorate(ympe, months);
            // A division's year shows the base it attributes, as the Statement of Contributions does after one: at the
            // cent.
            Money shown = divisions.dividesBase(year, from, to)
                    ? Money.ofDollars(parts.base())
                    : inputs.record().earningsIn(year, disabled).plus(seContributory);
            return Segment.builder()
                    .year(year)
                    .earnings(shown)
                    .ympe(Money.ofDollars(inPeriod))
                    .ratio(counted == 0 ? Ratio.ZERO : parts.base().dividedBy(maximum))
                    .additionalRatio(parts.first().dividedBy(inPeriod))
                    .secondRatio(parts.second().dividedBy(inPeriod))
                    .atOrUnderExemption(parts.base().compareTo(exemption) <= 0);
        }

        /** s. 53.2(1); (b) uses s. 17, 17.1 prorated for 18, 70, death and disability only. */
        private Ratio secondUnadjustedPensionableEarnings(
                Money earnings, Ratio maximum, Year year, int counted, int contributory) {
            Money yampe = tables.yampe(year, growth);
            if (yampe == null) {
                return Ratio.ZERO;
            }
            Ratio dollars = Ratio.inDollars(earnings);
            Ratio additional = prorate(yampe, counted);
            Ratio overMaximum = dollars.min(additional).minus(maximum).atLeastZero();
            Ratio contributedOn = dollars.min(prorate(yampe, contributory))
                    .minus(prorate(tables.ympe(year, growth), contributory))
                    .atLeastZero();
            Ratio band = additional.minus(maximum);
            return overMaximum.min(contributedOn).min(band);
        }
    }

    /** s. 49(c): months excluded from the contributory period by reason of disability. */
    int disabledMonths() {
        return segments.stream()
                .filter(Segment::disability)
                .mapToInt(Segment::months)
                .sum();
    }

    /** s. 49: months in the contributory period, excluding disability (c) and nil child-rearing years (d). */
    int contributoryMonths() {
        return segments.stream()
                .filter(s -> !s.disability() && !(s.childRearing() && s.atOrUnderExemption()))
                .mapToInt(Segment::months)
                .sum();
    }

    /** s. 49(c), (d). */
    boolean excludes(YearMonth month) {
        if (month.isBefore(start) || month.isAfter(end)) {
            return false;
        }
        if (excluded(disabilities, month)) {
            return true;
        }
        Year year = Year.from(month);
        return recipient(familyAllowance, month)
                && segments.stream().anyMatch(s -> s.year().equals(year) && s.atOrUnderExemption());
    }

    // Asked for each month of each year of the period, of lists most often empty: a loop, not a stream a month.
    private static boolean excluded(List<DisabilityExclusion> disabilities, YearMonth month) {
        for (var d : disabilities) {
            if (d.excludes(month)) {
                return true;
            }
        }
        return false;
    }

    private static boolean recipient(CppEarningsRecord record, YearMonth month) {
        return recipient(record.getFamilyAllowanceMonths(), month);
    }

    private static boolean recipient(List<FamilyAllowanceMonths> familyAllowance, YearMonth month) {
        for (var child : familyAllowance) {
            if (child.includes(month)) {
                return true;
            }
        }
        return false;
    }

    private static int notExcluded(List<DisabilityExclusion> disabilities, YearMonth from, YearMonth to) {
        int months = 0;
        for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
            if (!excluded(disabilities, month)) {
                months++;
            }
        }
        return months;
    }

    /**
     * s. 53(1)(b)(i)(B), 53.1(1)(b)(i)(B), 53.2(1)(b)(iii): takes the required s. 10 contributions from
     * {@code PayrollDeductionCalculator.onReturn} and divides each part by its self-employed contribution rate.
     */
    static EarningsDivisions.Parts selfEmployedUnadjusted(
            SelfEmployedYear input, CppTables tables, PayrollDeductionCalculator deductions, InflationIndex growth) {
        Year year = input.year();
        Money empEarnings = input.empEarnings();
        Money totalEarnings = input.totalEarnings();
        Ratio maximum = input.maximum();
        Ratio exemption = input.exemption();
        @Nullable YearMonth electedToStop = input.electedToStop();
        @Nullable YearMonth death = input.death();
        @Nullable YearMonth firstPayment = input.firstPayment();
        Set<Integer> disabledMonths = new HashSet<>();
        for (int m = 1; m <= MONTHS_IN_YEAR; m++) {
            if (input.disabled().test(year.atMonth(m))) {
                disabledMonths.add(m);
            }
        }
        var contributor = PayrollDeductionCalculator.Contributor.builder()
                .birthDate(input.birth())
                .dateOfDeath(death != null && Year.from(death).equals(year) ? death.atEndOfMonth() : null)
                .electedToStop(
                        electedToStop != null && !Year.from(electedToStop).isAfter(year) ? electedToStop : null)
                .disabledMonths(disabledMonths)
                .build();
        boolean hasEmployment = empEarnings.isPositive();
        Money onReturnExemption =
                firstPayment != null && Year.from(firstPayment).equals(year)
                        ? deductions.basicExemptionInPensionYear(
                                year, contributor, hasEmployment, firstPayment, totalEarnings, growth)
                        : null;
        int maxMonths = deductions.contributoryMonths(year, contributor);
        List<PayrollDeductionCalculator.T4Earnings> slips;
        PayrollDeductions.CppContributions empContrib = null;
        if (hasEmployment) {
            Factor maxFactor = Factor.of(maxMonths).dividedBy(Factor.of(MONTHS_IN_YEAR));
            var empReq = onReturnExemption != null
                    ? deductions.deductions(year, empEarnings, maxFactor, onReturnExemption, Money.ZERO, growth)
                    : deductions.deductions(year, empEarnings, maxFactor, Money.ZERO, growth);
            empContrib = empReq.cpp();
            slips = List.of(PayrollDeductionCalculator.T4Earnings.builder()
                    .pensionableEarnings(empEarnings)
                    .insurableEarnings(Money.ZERO)
                    .deducted(PayrollDeductionCalculator.Deducted.builder()
                            .cpp(empContrib.base().plus(empContrib.firstAdditional()))
                            .secondAdditionalCpp(empContrib.secondAdditional())
                            .eiPremiums(Money.ZERO)
                            .eiPremiumsNotDeducted(Money.ZERO)
                            .build())
                    .build());
        } else {
            slips = List.of();
        }
        var returned = deductions.onReturn(year, contributor, slips, input.seRaw(), onReturnExemption, growth);
        var seReq = returned.selfEmployedRequired();
        var cppTable = tables.contributions().forYear(year, growth);
        var seRates = cppTable.selfEmployedRates();
        var empRates = cppTable.getEmployeeRates();
        Ratio empBase = empContrib == null
                ? Ratio.ZERO
                : Ratio.inDollars(empContrib.base()).dividedBy(Ratio.of(empRates.getBaseRate()));
        Ratio empFirst = empContrib == null
                ? Ratio.ZERO
                : Ratio.inDollars(empContrib.firstAdditional()).dividedBy(Ratio.of(empRates.getFirstAdditionalRate()));
        Ratio empSecond = empContrib == null
                ? Ratio.ZERO
                : Ratio.inDollars(empContrib.secondAdditional())
                        .dividedBy(Ratio.of(empRates.getSecondAdditionalRate()));
        Ratio seBase = Ratio.inDollars(seReq.base()).dividedBy(Ratio.of(seRates.getBaseRate()));
        Ratio seFirst = Ratio.inDollars(seReq.firstAdditional()).dividedBy(Ratio.of(seRates.getFirstAdditionalRate()));
        Ratio seSecond =
                Ratio.inDollars(seReq.secondAdditional()).dividedBy(Ratio.of(seRates.getSecondAdditionalRate()));
        Ratio total = Ratio.inDollars(totalEarnings);
        Ratio baseUpe = total.compareTo(exemption) <= 0
                ? Ratio.ZERO
                : total.min(empBase.plus(seBase).plus(exemption)).min(maximum);
        Ratio firstUpe = total.compareTo(exemption) <= 0
                ? Ratio.ZERO
                : total.min(empFirst.plus(seFirst).plus(exemption)).min(maximum);
        Money yampe = tables.yampe(year, growth);
        Ratio secondUpe;
        if (yampe == null) {
            secondUpe = Ratio.ZERO;
        } else {
            Ratio additional = prorate(yampe, input.counted());
            Ratio overMax = total.min(additional).minus(maximum).atLeastZero();
            secondUpe = overMax.min(empSecond.plus(seSecond)).min(additional.minus(maximum));
        }
        return EarningsDivisions.Parts.builder()
                .base(baseUpe)
                .first(firstUpe)
                .second(secondUpe)
                .build();
    }

    /**
     * Months in {@code year} by which self-employed earnings are prorated (CPP Act s. 13(1)(a), (b), (d), (2)): turning
     * 18 or 70, disability exclusions, and an election to stop (before the election month in its year; zero in later
     * years). Death does not prorate self-employed earnings (s. 13(1)(a)).
     */
    static int selfEmployedMonths(
            LocalDate birth,
            Year year,
            @Nullable YearMonth electedToStop,
            Predicate<YearMonth> disabled,
            CppTables tables) {
        YearMonth start = YearMonth.from(birth.plusYears(tables.calculation().getContributoryPeriodStartAge()))
                .plusMonths(1);
        YearMonth end = YearMonth.from(birth.plusYears(tables.latestAge()));
        if (electedToStop != null) {
            if (Year.from(electedToStop).isBefore(year)) {
                return 0;
            }
            if (Year.from(electedToStop).equals(year)) {
                end = min(end, electedToStop.minusMonths(1));
            }
        }
        YearMonth from = max(start, year.atMonth(1));
        YearMonth to = min(end, year.atMonth(12));
        if (from.isAfter(to)) {
            return 0;
        }
        int months = 0;
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
            if (!disabled.test(m)) {
                months++;
            }
        }
        return months;
    }

    static Money prorateCents(Money annual, int months) {
        return months == MONTHS_IN_YEAR
                ? annual
                : annual.toWorking()
                        .times(months)
                        .dividedBy(MONTHS_IN_YEAR)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * s. 53(1), 53.1(1): the least of the earnings, those contributed on plus the exemption (the same, s. 8(1), (1.1),
     * 16, 19), and the {@code maximum}; nil at or under the exemption.
     */
    private static Ratio unadjustedPensionableEarnings(Money earnings, Ratio maximum, Ratio exemption) {
        Ratio dollars = Ratio.inDollars(earnings);
        return dollars.compareTo(exemption) <= 0 ? Ratio.ZERO : dollars.min(maximum);
    }

    /**
     * s. 49(a): the later of January 1966 and the month after the 18th birthday's, when 18 is reached (s. 2(2)).
     */
    static YearMonth start(LocalDate birth, CppTables tables) {
        var rules = tables.calculation();
        return max(
                YearMonth.from(birth.plusYears(rules.getContributoryPeriodStartAge()))
                        .plusMonths(1),
                rules.getContributoryPeriodEarliestYear().atMonth(1));
    }

    /** An annual amount for {@code months} of the year (CPP Act ss. 17, 17.1, 19), exact in dollars. */
    static Ratio prorate(Money annual, int months) {
        Ratio dollars = Ratio.inDollars(annual);
        return months == MONTHS_IN_YEAR ? dollars : dollars.times(months).dividedBy(MONTHS_IN_YEAR);
    }

    static int months(YearMonth from, YearMonth to) {
        return (to.getYear() - from.getYear()) * 12 + to.getMonthValue() - from.getMonthValue() + 1;
    }

    static YearMonth max(YearMonth a, YearMonth b) {
        return a.isAfter(b) ? a : b;
    }

    static YearMonth min(YearMonth a, YearMonth b) {
        return a.isBefore(b) ? a : b;
    }
}
