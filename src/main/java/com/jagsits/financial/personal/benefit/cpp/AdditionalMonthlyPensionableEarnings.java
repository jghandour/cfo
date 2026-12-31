package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.max;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.min;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.FamilyAllowanceMonths;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * s. 48.1, 48.2: Σ over the 480 highest months in the additional contributory period (s. 49.1, 49.2) of the month's
 * ratio ÷ 480. A year's ratio is its unadjusted earnings ÷ its YMPE, each month's (s. 52.1, 52.2): first s. 53.1,
 * phased in for 2019 to 2022 (s. 51(1.1)); second s. 53.2; a family allowance recipient's year the attribution where
 * greater (s. 53.3 to 53.6). A month excluded by reason of disability takes the value s. 51.1 or 51.2 drops in
 * instead, where greater (s. 51(1)(b), (c)).
 */
final class AdditionalMonthlyPensionableEarnings {

    private static final int MONTHS_IN_YEAR = 12;

    private AdditionalMonthlyPensionableEarnings() {}

    /**
     * A year in the additional contributory period.
     *
     * @param months  its months in the period
     * @param counted those not excluded by reason of disability (s. 19's basic exemption's)
     * @param own     its own unadjusted earnings ÷ its YMPE prorated by {@code months}
     */
    @Builder(toBuilder = true)
    private record YearIn(int months, int counted, Ratio own) {

        YearIn {
            requireNonNull(own);
        }
    }

    @Builder(toBuilder = true)
    private record MonthsAt(Ratio value, int months) {

        MonthsAt {
            requireNonNull(value);
        }
    }

    @Builder(toBuilder = true)
    private record Additional(YearMonth start, YearMonth end, boolean second, Map<Year, YearIn> years) {

        Additional {
            requireNonNull(start);
            requireNonNull(end);
            years = Maps.copyOf(years);
        }

        int months(Year year) {
            return Optional.ofNullable(years.get(year)).map(YearIn::months).orElse(0);
        }

        int months(YearMonth from, YearMonth to) {
            YearMonth first = max(from, start);
            YearMonth last = min(to, end);
            return last.isBefore(first) ? 0 : ContributoryPeriod.months(first, last);
        }
    }

    /**
     * @param disabilityPension for a disability pension, whose months excluded by reason of disability keep their own
     * earnings: s. 51.1's and 51.2's values are for a pension or benefit other than a disability pension (s. 51(1)(b),
     * (c))
     */
    static Ratio first(ContributoryPeriod period, CppTables tables, InflationIndex growth, boolean disabilityPension) {
        return average(
                additional(period, tables.calculation().getFirstAdditionalStartYear(), false),
                period,
                tables,
                growth,
                disabilityPension);
    }

    static Ratio second(ContributoryPeriod period, CppTables tables, InflationIndex growth, boolean disabilityPension) {
        return average(
                additional(period, tables.calculation().getSecondAdditionalStartYear(), true),
                period,
                tables,
                growth,
                disabilityPension);
    }

    private static Ratio average(
            Additional additional,
            ContributoryPeriod period,
            CppTables tables,
            InflationIndex growth,
            boolean disabilityPension) {
        var ratios = withChildRearingAttribution(additional, period.familyAllowance(), tables, growth);
        var dropIns = disabilityPension
                ? Map.<DisabilityExclusion, Ratio>of()
                : dropIns(additional, period.disabilities(), ratios, tables.calculation());
        return highestMonthsAverage(
                monthValues(additional, period.disabilities(), ratios, dropIns, tables.calculation()),
                tables.calculation());
    }

    /** The period from {@code startYear} (s. 49.1, 49.2) and each year's months and own ratio (s. 53.1, 53.2). */
    private static Additional additional(ContributoryPeriod period, Year startYear, boolean second) {
        var years = new TreeMap<Year, YearIn>();
        for (var s : period.segments()) {
            if (!s.year().isBefore(startYear)) {
                var known = years.get(s.year());
                years.put(
                        s.year(),
                        YearIn.builder()
                                .months((known == null ? 0 : known.months()) + s.months())
                                .counted((known == null ? 0 : known.counted()) + (s.disability() ? 0 : s.months()))
                                .own(second ? s.secondRatio() : s.additionalRatio())
                                .build());
            }
        }
        return Additional.builder()
                .start(max(period.start(), startYear.atMonth(1)))
                .end(period.end())
                .second(second)
                .years(years)
                .build();
    }

    /**
     * Each year's ratio, its own or, for a year during which the contributor was a family allowance recipient, the
     * greatest attributed for a child where greater (s. 53.3(2), 53.4(2), 53.5, 53.6): the years in order, the children
     * by when they became a recipient for them, so an earlier attribution is there for a later one.
     */
    private static Map<Year, Ratio> withChildRearingAttribution(
            Additional additional, List<FamilyAllowanceMonths> children, CppTables tables, InflationIndex growth) {
        return new ChildRearingAttribution(additional, tables, growth).ratios(children);
    }

    @RequiredArgsConstructor
    private static final class ChildRearingAttribution {

        private final Additional additional;
        private final CppTables tables;
        private final InflationIndex growth;
        private final Map<Year, Ratio> ratios = new TreeMap<>();
        private final Map<FamilyAllowanceMonths, Map<Year, Ratio>> attributed = new HashMap<>();

        Map<Year, Ratio> ratios(List<FamilyAllowanceMonths> children) {
            var byBecoming = children.stream()
                    .sorted(comparing(FamilyAllowanceMonths::getFrom))
                    .toList();
            additional.years().forEach((year, in) -> {
                Ratio ratio = in.own();
                for (var child : byBecoming) {
                    if (!recipientDuring(child, year)) {
                        continue;
                    }
                    Ratio share = attribution(child, year);
                    if (isAttributed(year, in, share)) {
                        attributed.computeIfAbsent(child, _ -> new HashMap<>()).put(year, share);
                        ratio = ratio.max(share);
                    }
                }
                ratios.put(year, ratio);
            });
            return ratios;
        }

        /** s. 53.3(1), 53.4(1). */
        private static boolean recipientDuring(FamilyAllowanceMonths child, Year year) {
            return !child.getFrom().isAfter(year.atMonth(12)) && !child.getTo().isBefore(year.atMonth(1));
        }

        /**
         * s. 53.3(1), 53.4(1): attributed where greater than the year's own unadjusted earnings and, for the first, its
         * basic exemption (s. 19; in the year the pension becomes payable 53.3(3)'s, the same proration).
         */
        private boolean isAttributed(Year year, YearIn in, Ratio share) {
            Ratio maximum = ContributoryPeriod.prorate(tables.ympe(year, growth), in.months());
            Ratio attributedAmount = maximum.times(share);
            boolean overExemption = additional.second()
                    || attributedAmount.compareTo(
                                    ContributoryPeriod.prorate(tables.basicExemption(year, growth), in.counted()))
                            > 0;
            return attributedAmount.compareTo(maximum.times(in.own())) > 0 && overExemption;
        }

        /**
         * The attribution for {@code year}, as a share of its YMPE: for the first (s. 53.3(1)) [(M1 × A + ... + M5 × E
         * + M6 × F + Q) ÷ R] × T ÷ T, A to E the five years before the year the contributor became a family allowance
         * recipient for the child, each its first additional unadjusted pensionable earnings ÷ its YMPE (prorated in
         * the year the period begins, 53.3(5)), by its months in the first additional contributory period (M1 at most
         * 12 − M6), M6 that year's months in it before the month they became one and F {@link #becameYearShare}, Q 0.4
         * for each month of 36 they're short of, R those months or 36, the greater. For the second (s. 53.4(1)): the
         * same of the earnings between the YMPE and the YAMPE ÷ their difference, without Q, T the year's difference.
         * Prorated by the year's months in the period where it begins or ends (53.3(4), 53.4(3)), as the year's own
         * ratio is.
         */
        private Ratio attribution(FamilyAllowanceMonths child, Year year) {
            var rules = tables.calculation();
            YearMonth became = child.getFrom();
            Year becameYear = Year.from(became);
            int m6 = additional.months(becameYear.atMonth(1), became.minusMonths(1));
            int yearsBefore = rules.getChildRearingAttributionYears();
            Ratio sum = Ratio.ZERO;
            int months = 0;
            for (int back = yearsBefore; back >= 1; back--) {
                Year y = becameYear.minusYears(back);
                int m = back == yearsBefore ? Math.min(additional.months(y), 12 - m6) : additional.months(y);
                if (m > 0) {
                    sum = sum.plus(toBand(ratios.getOrDefault(y, Ratio.ZERO), y).times(m));
                    months += m;
                }
            }
            if (m6 > 0) {
                sum = sum.plus(becameYearShare(child, becameYear, m6).times(m6));
                months += m6;
            }
            int least = rules.getChildRearingAttributionMonths();
            if (!additional.second() && months < least) {
                sum = sum.plus(
                        Ratio.of(rules.getChildRearingAttributionMinimumRate()).times(least - months));
            }
            int divisor = Math.max(least, months);
            return additional.second() ? sum.dividedBy(ympeToBand(year).times(divisor)) : sum.dividedBy(divisor);
        }

        /**
         * F, in the year the contributor became a family allowance recipient for the child: (a) "where an amount has
         * been previously attributed by this section for the year ..., that amount", read as the share of that year's T
         * it is, as A to E are shares, the greatest attributed for a child they became a recipient for earlier; (b)(ii)
         * the lesser of 1 and G/[H × (M6/12)], G the year's own unadjusted earnings, H its YMPE (or the difference).
         */
        private Ratio becameYearShare(FamilyAllowanceMonths child, Year becameYear, int m6) {
            int monthsInYear = additional.months(becameYear);
            var earlier = attributed.entrySet().stream()
                    .filter(e -> e.getKey().getFrom().isBefore(child.getFrom())
                            && e.getValue().containsKey(becameYear))
                    .map(e -> e.getValue().get(becameYear))
                    .max(Ratio::compareTo);
            if (earlier.isPresent()) {
                return toBand(earlier.get(), becameYear).times(monthsInYear).dividedBy(MONTHS_IN_YEAR);
            }
            Ratio own = toBand(getRequired(additional.years(), becameYear).own(), becameYear);
            return Ratio.ONE.min(own.times(monthsInYear).dividedBy(m6));
        }

        private Ratio toBand(Ratio ratio, Year year) {
            return additional.second() ? ratio.times(ympeToBand(year)) : ratio;
        }

        private Ratio ympeToBand(Year year) {
            Money ympe = tables.ympe(year, growth);
            return Ratio.of(ympe, requireNonNull(tables.yampe(year, growth)).minus(ympe));
        }
    }

    private static Map<DisabilityExclusion, Ratio> dropIns(
            Additional additional,
            List<DisabilityExclusion> disabilities,
            Map<Year, Ratio> ratios,
            CppPensionTables.Calculation rules) {
        var dropIns = new HashMap<DisabilityExclusion, Ratio>();
        disabilities.forEach(d -> dropIns.put(d, dropIn(additional, d, disabilities, ratios, dropIns, rules)));
        return dropIns;
    }

    /**
     * A disability's months' value (s. 51.1(1), 51.2(1)): [(M1 × A + ... + M6 × F + M7 × G) ÷ R] × 0.7, A to F each of
     * the six years before the one they became disabled in (s. 51.3)'s ratio or any value found for a month of it, the
     * greater, G the lesser of 1 and the onset year's earnings ÷ its YMPE × M7 ÷ 12, or a value found for a month of
     * it, the greater, each by its months in the additional contributory period (M7 the onset year's to the month
     * disabled, M1 at most 12 − M7), R their months, at least 1.
     */
    private static Ratio dropIn(
            Additional additional,
            DisabilityExclusion d,
            List<DisabilityExclusion> disabilities,
            Map<Year, Ratio> ratios,
            Map<DisabilityExclusion, Ratio> dropIns,
            CppPensionTables.Calculation rules) {
        Year onset = Year.from(d.onset());
        int m7 = additional.months(onset.atMonth(1), d.onset());
        int yearsBefore = rules.getDisabilityDropInYears();
        Ratio sum = Ratio.ZERO;
        int months = 0;
        for (int back = yearsBefore; back >= 1; back--) {
            Year y = onset.minusYears(back);
            int m = back == yearsBefore ? Math.min(additional.months(y), 12 - m7) : additional.months(y);
            if (m > 0) {
                Ratio ratio = ratios.getOrDefault(y, Ratio.ZERO).max(foundIn(additional, y, d, disabilities, dropIns));
                sum = sum.plus(ratio.times(m));
                months += m;
            }
        }
        if (m7 > 0) {
            Ratio own = ratios.getOrDefault(onset, Ratio.ZERO)
                    .times(additional.months(onset))
                    .dividedBy(m7);
            sum = sum.plus(Ratio.ONE
                    .min(own)
                    .max(foundIn(additional, onset, d, disabilities, dropIns))
                    .times(m7));
            months += m7;
        }
        return sum.times(Ratio.of(rules.getDisabilityDropInRate())).dividedBy(Math.max(1, months));
    }

    private static Ratio foundIn(
            Additional additional,
            Year year,
            DisabilityExclusion d,
            List<DisabilityExclusion> disabilities,
            Map<DisabilityExclusion, Ratio> dropIns) {
        Ratio found = Ratio.ZERO;
        for (YearMonth month = year.atMonth(1); !month.isAfter(year.atMonth(12)); month = month.plusMonths(1)) {
            var other = excludedBy(disabilities, month);
            if (other.isPresent() && other.get().from().isBefore(d.from()) && additional.months(month, month) > 0) {
                found = found.max(dropIns.getOrDefault(other.get(), Ratio.ZERO));
            }
        }
        return found;
    }

    /**
     * s. 51(1)(b)(ii), (c)(ii): the highest value determined for any of the 72 months before the month deemed
     * disabled, s. 42(2)(b)'s (s. 51.3 deems only for 51.1 and 51.2).
     */
    private static Ratio earlier(
            Additional additional,
            DisabilityExclusion d,
            List<DisabilityExclusion> disabilities,
            Map<DisabilityExclusion, Ratio> dropIns,
            CppPensionTables.Calculation rules) {
        Ratio found = Ratio.ZERO;
        for (YearMonth month = d.from().minusMonths(rules.getDisabilityDropInEarlierMonths());
                month.isBefore(d.from());
                month = month.plusMonths(1)) {
            var other = excludedBy(disabilities, month);
            if (other.isPresent() && !other.get().equals(d) && additional.months(month, month) > 0) {
                found = found.max(dropIns.getOrDefault(other.get(), Ratio.ZERO));
            }
        }
        return found;
    }

    private static Optional<DisabilityExclusion> excludedBy(List<DisabilityExclusion> disabilities, YearMonth month) {
        // Asked for each month of each year: a loop, not a stream a month.
        for (var d : disabilities) {
            if (d.excludes(month)) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    /**
     * Each year's months at their values: the year's ratio, or a disability's month the greatest of (i) its value,
     * (ii) the highest of the 72 months before it was deemed disabled, and (iii) its own (s. 51(1)(b), (c)); the first
     * additional's phased in for 2019 to 2022 (s. 51(1.1)); the highest first, months at nil left out.
     */
    private static List<MonthsAt> monthValues(
            Additional additional,
            List<DisabilityExclusion> disabilities,
            Map<Year, Ratio> ratios,
            Map<DisabilityExclusion, Ratio> dropIns,
            CppPensionTables.Calculation rules) {
        var valued = new ArrayList<MonthsAt>();
        additional.years().forEach((year, in) -> {
            Ratio own = ratios.getOrDefault(year, Ratio.ZERO);
            var disabled = new HashMap<DisabilityExclusion, Integer>();
            for (YearMonth month = year.atMonth(1); !month.isAfter(year.atMonth(12)); month = month.plusMonths(1)) {
                if (additional.months(month, month) > 0) {
                    excludedBy(disabilities, month).ifPresent(d -> disabled.merge(d, 1, Integer::sum));
                }
            }
            int ownMonths = in.months()
                    - disabled.values().stream().mapToInt(Integer::intValue).sum();
            add(valued, own, ownMonths, year, additional, rules);
            disabled.forEach((d, months) -> add(
                    valued,
                    dropIns.getOrDefault(d, Ratio.ZERO)
                            .max(earlier(additional, d, disabilities, dropIns, rules))
                            .max(own),
                    months,
                    year,
                    additional,
                    rules));
        });
        valued.sort(comparing(MonthsAt::value).reversed());
        return valued;
    }

    private static void add(
            List<MonthsAt> valued,
            Ratio ratio,
            int months,
            Year year,
            Additional additional,
            CppPensionTables.Calculation rules) {
        Ratio value = additional.second()
                ? ratio
                : ratio.times(Ratio.of(rules.getFirstAdditionalPhaseInRates().getOrDefault(year, Rate.ONE)));
        if (months > 0 && value.isPositive()) {
            valued.add(MonthsAt.builder().value(value).months(months).build());
        }
    }

    /** s. 48.1, 48.2: ÷ 480; a year's months can be split. */
    private static Ratio highestMonthsAverage(List<MonthsAt> highestFirst, CppPensionTables.Calculation rules) {
        int left = rules.getAdditionalBestMonths();
        Ratio sum = Ratio.ZERO;
        for (var each : highestFirst) {
            int taken = Math.min(left, each.months());
            sum = sum.plus(each.value().times(taken));
            left -= taken;
            if (left == 0) {
                break;
            }
        }
        return sum.dividedBy(rules.getAdditionalBestMonths());
    }
}
