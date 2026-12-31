package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.Segment;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;

/** s. 48. */
@Builder(toBuilder = true)
record AverageMonthlyPensionableEarnings(
        Ratio average, Map<Segment, Integer> counted, Map<Segment, CppYear.Type> reasons) {

    AverageMonthlyPensionableEarnings {
        requireNonNull(average);
        counted = unmodifiableMap(new LinkedHashMap<>(counted));
        reasons = unmodifiableMap(new LinkedHashMap<>(reasons));
    }

    /**
     * The months the deductions stop at. The basic number of contributory months is 120 less the months excluded by
     * reason of disability (s. 42(1)).
     *
     * @param least   s. 48(1)'s divisor at least and s. 48(2)'s floor: the basic number, 36 for a survivor's pension
     *     and death benefit (s. 57(3); s. 48(2)(a)(ii)), 48 for a disability pension (s. 56(4); 24 in 1997, (4.1); s.
     *     48(2)(a)(i), (i.1))
     * @param basic   s. 48(3)'s floor, the basic number
     * @param dropout s. 48(4)'s, 120
     */
    @Builder(toBuilder = true)
    private record Floors(int least, int basic, int dropout) {}

    enum Floor {
        BASIC_NUMBER,
        SURVIVOR,
        DISABILITY
    }

    /**
     * s. 48(2)(a): the child-rearing deduction where it raises the average.
     *
     * @param disabilityMonths a disability pension's floor
     */
    static AverageMonthlyPensionableEarnings of(
            ContributoryPeriod period,
            Floor floor,
            int disabilityMonths,
            Rate dropoutRate,
            CppPensionTables.Calculation rules) {
        var floors = floors(period, floor, disabilityMonths, rules);
        var childRearing = childRearingMonths(period, floors);
        var without = afterDeductions(period.segments(), Map.of(), floors, dropoutRate);
        if (childRearing.isEmpty()) {
            return without;
        }
        var with = afterDeductions(period.segments(), childRearing, floors, dropoutRate);
        return with.average().compareTo(without.average()) > 0 ? with : without;
    }

    private static Floors floors(
            ContributoryPeriod period, Floor floor, int disabilityMonths, CppPensionTables.Calculation rules) {
        int disabled = period.segments().stream()
                .filter(Segment::disability)
                .mapToInt(Segment::months)
                .sum();
        int basic = Math.max(0, rules.getMinimumMonthsAfterDropout() - disabled);
        int least = switch (floor) {
            case BASIC_NUMBER -> basic;
            case SURVIVOR -> rules.getSurvivorMinimumMonthsAfterDropout();
            case DISABILITY -> disabilityMonths;
        };
        return Floors.builder()
                .least(least)
                .basic(basic)
                .dropout(rules.getMinimumMonthsAfterDropout())
                .build();
    }

    /**
     * s. 48(2)(a): the family allowance recipient's months with pensionable earnings less than the average calculated
     * without regard to (3) and (4), the lowest first while the months left stay at least its floor. A family
     * allowance recipient's months in a year at or under the basic exemption are out of the contributory period
     * already (s. 49(d)).
     */
    private static Map<Segment, Integer> childRearingMonths(ContributoryPeriod period, Floors floors) {
        var inPeriod = period.segments().stream()
                .filter(s -> !s.disability() && !outOfPeriod(s))
                .toList();
        int months = inPeriod.stream().mapToInt(Segment::months).sum();
        Ratio total = inPeriod.stream().map(s -> s.ratio().times(s.months())).reduce(Ratio.ZERO, Ratio::plus);
        int divisor = Math.max(months, floors.least());
        var deducted = new HashMap<Segment, Integer>();
        int left = Math.max(0, months - floors.least());
        for (var s : inPeriod.stream()
                .filter(s -> s.childRearing() && s.ratio().times(divisor).compareTo(total) < 0)
                .sorted(comparing(Segment::ratio))
                .toList()) {
            int take = Math.min(left, s.months());
            if (take > 0) {
                deducted.put(s, take);
                left -= take;
            }
        }
        return deducted;
    }

    /** s. 49(d). */
    private static boolean outOfPeriod(Segment s) {
        return s.childRearing() && s.atOrUnderExemption();
    }

    @Builder(toBuilder = true)
    private record Part(Segment segment, int months) {

        Part {
            requireNonNull(segment);
        }
    }

    @Builder(toBuilder = true)
    private record Kept(Segment segment, int after65, int dropped, int months) {

        Kept {
            requireNonNull(segment);
        }

        Optional<CppYear.Type> findReason() {
            if (after65 > 0) {
                return Optional.of(CppYear.Type.AFTER_65);
            }
            return dropped > 0 ? Optional.of(CppYear.Type.DROPOUT) : Optional.empty();
        }
    }

    /**
     * The average over what the deductions leave, over the months left or the least, the greater (s. 48(1), 57(3)):
     * the child-rearing months given (s. 48(2)), then as many of the lowest months as there are months after 65 (s.
     * 48(3), at most down to the basic number), then s. 48(4)(a)(i)'s percentage of the rest, a fraction a whole month
     * (s. 48(4), at most down to 120), each the lowest months wherever they fall.
     */
    private static AverageMonthlyPensionableEarnings afterDeductions(
            List<Segment> segments, Map<Segment, Integer> childRearing, Floors floors, Rate dropoutRate) {
        var kept = dropOuts(pool(segments, childRearing), floors, dropoutRate);
        return AverageMonthlyPensionableEarnings.builder()
                .average(averageRatio(kept, floors))
                .counted(counted(segments, kept))
                .reasons(reasons(segments, childRearing, kept))
                .build();
    }

    private static List<Part> pool(List<Segment> segments, Map<Segment, Integer> childRearing) {
        return segments.stream()
                .filter(s -> !s.disability() && !outOfPeriod(s))
                .map(s -> Part.builder()
                        .segment(s)
                        .months(s.months() - childRearing.getOrDefault(s, 0))
                        .build())
                .sorted(comparing(p -> p.segment().ratio()))
                .toList();
    }

    private static List<Kept> dropOuts(List<Part> pool, Floors floors, Rate dropoutRate) {
        int poolMonths = pool.stream().mapToInt(Part::months).sum();
        int over65 = after65DropOut(pool, poolMonths, floors);
        int general = generalDropOut(poolMonths - over65, floors, dropoutRate);
        var kept = new ArrayList<Kept>();
        for (var p : pool) {
            int forAfter65 = Math.min(over65, p.months());
            over65 -= forAfter65;
            int dropped = Math.min(general, p.months() - forAfter65);
            general -= dropped;
            kept.add(Kept.builder()
                    .segment(p.segment())
                    .after65(forAfter65)
                    .dropped(dropped)
                    .months(p.months() - forAfter65 - dropped)
                    .build());
        }
        return kept;
    }

    private static Ratio averageRatio(List<Kept> kept, Floors floors) {
        Ratio sum =
                kept.stream().map(k -> k.segment().ratio().times(k.months())).reduce(Ratio.ZERO, Ratio::plus);
        int months = kept.stream().mapToInt(Kept::months).sum();
        return divide(sum, Math.max(months, floors.least()));
    }

    private static Map<Segment, Integer> counted(List<Segment> segments, List<Kept> kept) {
        var counted = new HashMap<Segment, Integer>();
        segments.stream().filter(AverageMonthlyPensionableEarnings::outOfPeriod).forEach(s -> counted.put(s, 0));
        kept.forEach(k -> counted.put(k.segment(), k.months()));
        return counted;
    }

    /**
     * Why a segment's months don't all count: child rearing (s. 48(2), 49(d)), a disability pension's months (out of
     * the contributory period, s. 49(c)), or a drop-out (s. 48(3), (4)), the later of these overriding the earlier.
     */
    private static Map<Segment, CppYear.Type> reasons(
            List<Segment> segments, Map<Segment, Integer> childRearing, List<Kept> kept) {
        var reasons = new HashMap<Segment, CppYear.Type>();
        childRearing.keySet().forEach(s -> reasons.put(s, CppYear.Type.CHILD_REARING));
        segments.stream()
                .filter(AverageMonthlyPensionableEarnings::outOfPeriod)
                .forEach(s -> reasons.put(s, CppYear.Type.CHILD_REARING));
        segments.stream().filter(Segment::disability).forEach(s -> reasons.put(s, CppYear.Type.DISABILITY));
        kept.forEach(k -> k.findReason().ifPresent(reason -> reasons.put(k.segment(), reason)));
        return reasons;
    }

    /** s. 48(3). */
    private static int after65DropOut(List<Part> pool, int poolMonths, Floors floors) {
        int after65 = pool.stream()
                .filter(p -> p.segment().after65())
                .mapToInt(Part::months)
                .sum();
        return Math.clamp(poolMonths - floors.basic(), 0, after65);
    }

    /** s. 48(4). */
    private static int generalDropOut(int remaining, Floors floors, Rate dropoutRate) {
        return remaining <= floors.dropout()
                ? 0
                : Math.min(
                        remaining - floors.dropout(),
                        BigDecimal.valueOf(remaining)
                                .multiply(dropoutRate.value())
                                .setScale(0, RoundingMode.CEILING)
                                .intValueExact());
    }

    /**
     * Nothing over no months (a contributory period all disability) is nothing.
     */
    private static Ratio divide(Ratio total, int months) {
        return months == 0 ? Ratio.ZERO : total.dividedBy(months);
    }
}
