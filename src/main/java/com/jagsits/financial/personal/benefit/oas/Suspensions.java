package com.jagsits.financial.personal.benefit.oas;

import static java.util.Comparator.comparing;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The months payment is suspended for being outside Canada (OAS Act s. 9(1) to (4)).
 */
final class Suspensions {

    private static final int MONTHS = 12;

    private Suspensions() {}

    /**
     * The suspensions of a pension approved on {@code approval} (or, for s. 7.1(4)(c), as if approved on the day the
     * person first qualified). s. 9(3): from six months after the end of the month they cease to reside in Canada to
     * the month before the one they resume residence in, unless they had resided there the years s. 9(4) names by then.
     * s. 9(1): outside Canada six consecutive months after becoming a pensioner, the month they left not counted, to
     * the month before the one they return in, unless the years s. 9(2) names at leaving; the months counted from the
     * later of the month they left and the month of approval.
     */
    static List<OasEstimate.Suspension> suspensions(OasTables tables, OasResidence residence, LocalDate approval) {
        var suspensions = new ArrayList<OasEstimate.Suspension>();
        int abroad = tables.getMinimumResidencyYearsAbroad() * MONTHS;
        long after = tables.getSuspensionMonthsAfterLeaving() + 1L;
        for (var away : residence.nonResidence()) {
            if (Totalization.abroadOn(tables, residence, away, approval) < abroad) {
                suspension(YearMonth.from(away.getFrom()).plusMonths(after), away.until())
                        .ifPresent(suspensions::add);
            }
        }
        for (var absence : residence.absences()) {
            if (Totalization.abroadOn(tables, residence, absence, approval) < abroad) {
                YearMonth left = YearMonth.from(absence.getFrom());
                YearMonth approved = YearMonth.from(approval);
                YearMonth counted = left.isAfter(approved) ? left : approved;
                suspension(counted.plusMonths(after), absence.until()).ifPresent(suspensions::add);
            }
        }
        return suspensions;
    }

    /**
     * From the month to the one before the month of return (LocalDate.MAX: none); none if that's before it.
     */
    static Optional<OasEstimate.Suspension> suspension(YearMonth from, LocalDate back) {
        if (back.equals(LocalDate.MAX)) {
            return Optional.of(OasEstimate.Suspension.builder().from(from).build());
        }
        YearMonth until = YearMonth.from(back).minusMonths(1);
        return until.isBefore(from)
                ? Optional.empty()
                : Optional.of(
                        OasEstimate.Suspension.builder().from(from).until(until).build());
    }

    /**
     * Each version's suspensions from its day (the first from the start) to the next's, a month in one only where every
     * version so far suspends it too: a later version keeping the pensions approved under earlier ones (SI/97-111 Art.
     * 8(3)) pays what any of them pays.
     *
     * @param from each version's first day, the first's ignored
     */
    static List<OasEstimate.Suspension> underVersions(List<LocalDate> from, List<List<OasEstimate.Suspension>> each) {
        var suspensions = new ArrayList<OasEstimate.Suspension>();
        List<OasEstimate.Suspension> common = each.getFirst();
        for (int i = 0; i < each.size(); i++) {
            if (i > 0) {
                common = overlap(common, each.get(i));
            }
            YearMonth start = i == 0 ? null : YearMonth.from(from.get(i));
            YearMonth end =
                    i + 1 < each.size() ? YearMonth.from(from.get(i + 1)).minusMonths(1) : null;
            for (var s : common) {
                YearMonth first = start != null && s.from().isBefore(start) ? start : s.from();
                YearMonth last =
                        end != null && s.findUntil().filter(end::isAfter).isEmpty() ? end : s.until();
                if (last == null || !last.isBefore(first)) {
                    suspensions.add(OasEstimate.Suspension.builder()
                            .from(first)
                            .until(last)
                            .build());
                }
            }
        }
        return joined(suspensions);
    }

    private static List<OasEstimate.Suspension> joined(List<OasEstimate.Suspension> suspensions) {
        var runs = new ArrayList<OasEstimate.Suspension>();
        for (var s : suspensions.stream()
                .sorted(comparing(OasEstimate.Suspension::from))
                .toList()) {
            var last = runs.isEmpty() ? null : runs.getLast();
            var lastUntil = last == null ? null : last.until();
            if (last != null && lastUntil != null && !lastUntil.plusMonths(1).isBefore(s.from())) {
                YearMonth until = s.findUntil().filter(lastUntil::isAfter).isPresent() ? lastUntil : s.until();
                runs.set(runs.size() - 1, last.toBuilder().until(until).build());
            } else {
                runs.add(s);
            }
        }
        return runs;
    }

    private static List<OasEstimate.Suspension> overlap(
            List<OasEstimate.Suspension> one, List<OasEstimate.Suspension> other) {
        var both = new ArrayList<OasEstimate.Suspension>();
        for (var a : one) {
            for (var b : other) {
                YearMonth first = a.from().isAfter(b.from()) ? a.from() : b.from();
                YearMonth last = a.findUntil()
                        .map(u -> b.findUntil().filter(u::isAfter).orElse(u))
                        .orElse(b.until());
                if (last == null || !last.isBefore(first)) {
                    both.add(OasEstimate.Suspension.builder()
                            .from(first)
                            .until(last)
                            .build());
                }
            }
        }
        return both;
    }

    static List<OasEstimate.Suspension> fromFirstPayment(List<OasEstimate.Suspension> suspensions, YearMonth first) {
        return suspensions.stream()
                .filter(s -> s.findUntil().filter(first::isAfter).isEmpty())
                .map(s -> s.from().isBefore(first) ? s.toBuilder().from(first).build() : s)
                .sorted(comparing(OasEstimate.Suspension::from))
                .toList();
    }
}
