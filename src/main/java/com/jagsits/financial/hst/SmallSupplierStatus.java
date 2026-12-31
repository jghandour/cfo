package com.jagsits.financial.hst;

import static java.util.Comparator.naturalOrder;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/**
 * ETA s. 148 over consecutive calendar quarters, those before the first given having had none. A person stops being a
 * small supplier at the supply that takes a quarter's taxable supplies over the limit (s. 148(2)), or at the second
 * month of a quarter whose four quarters before are over it (s. 148(1): the quarter before covers its first month).
 * From then it must be registered (s. 240(1)) and, registered, charges the tax on every supply (s. 166 spares only a
 * small supplier that isn't a registrant): a later quarter back under the limit doesn't end a registration, which a
 * small supplier may cancel only after a year (s. 242(2)), so the first day it isn't one is the answer.
 */
final class SmallSupplierStatus {

    private static final int QUARTERS_TESTED = 4;
    private static final int MONTHS_A_QUARTER = 3;

    private SmallSupplierStatus() {}

    static HstComparison.SmallSupplier of(HstRequest.SmallSupplierQuarters given, Money limit) {
        int count = given.getQuarters().size();
        Optional<LocalDate> ends = IntStream.rangeClosed(0, count)
                .mapToObj(k -> endsIn(given, k, limit))
                .flatMap(Optional::stream)
                .findFirst();
        LocalDate afterLast = given.start(count);
        return HstComparison.SmallSupplier.builder()
                .smallSupplier(ends.filter(day -> day.isBefore(afterLast)).isEmpty())
                .notSmallSupplierFrom(ends.orElse(null))
                .quarters(IntStream.range(0, count)
                        .mapToObj(k -> quarter(given, k))
                        .toList())
                .build();
    }

    /**
     * The day in the quarter {@code k} after the first given that it stops being a small supplier, if it does: the
     * quarter after the last given has only its four quarters before.
     */
    private static Optional<LocalDate> endsIn(HstRequest.SmallSupplierQuarters given, int k, Money limit) {
        LocalDate start = given.start(k);
        Optional<LocalDate> pastFourQuarters =
                fourQuartersBefore(given, k).isGreaterThan(limit) ? Optional.of(start.plusMonths(1)) : Optional.empty();
        Optional<LocalDate> pastQuarter = k < given.getQuarters().size()
                        && given.getQuarters().get(k).total().isGreaterThan(limit)
                ? Optional.of(overThresholdOn(given, k, limit))
                : Optional.empty();
        return Stream.of(pastQuarter, pastFourQuarters)
                .flatMap(Optional::stream)
                .min(naturalOrder());
    }

    private static Money fourQuartersBefore(HstRequest.SmallSupplierQuarters given, int k) {
        return IntStream.range(Math.max(0, k - QUARTERS_TESTED), k)
                .mapToObj(i -> given.getQuarters().get(i).total())
                .collect(Money.summing());
    }

    private static LocalDate overThresholdOn(HstRequest.SmallSupplierQuarters given, int k, Money limit) {
        var quarter = given.getQuarters().get(k);
        return quarter.findOverThresholdOn()
                .orElseGet(() -> passesEvenly(given.start(k), given.start(k + 1), quarter.total(), limit));
    }

    /**
     * The day the quarter's supplies, spread evenly through its days, pass the limit: the first whose share of them
     * with the days before is over it.
     */
    private static LocalDate passesEvenly(LocalDate start, LocalDate next, Money total, Money limit) {
        long days = ChronoUnit.DAYS.between(start, next);
        long day = LongStream.rangeClosed(1, days)
                .filter(d -> total.times(d).isGreaterThan(limit.times(days)))
                .findFirst()
                .orElse(days);
        return start.plusDays(day - 1);
    }

    private static HstComparison.CalendarQuarter quarter(HstRequest.SmallSupplierQuarters given, int k) {
        LocalDate start = given.start(k);
        return HstComparison.CalendarQuarter.builder()
                .year(Year.from(start))
                .quarter((start.getMonthValue() - 1) / MONTHS_A_QUARTER + 1)
                .taxableSupplies(given.getQuarters().get(k).total())
                .lastFourQuarters(fourQuartersBefore(given, k + 1))
                .build();
    }
}
