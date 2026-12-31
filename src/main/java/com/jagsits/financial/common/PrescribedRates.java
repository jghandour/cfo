package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/** reference/tax/prescribed-rates.json: by quarter (Income Tax Regulations s. 4301(c)). */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class PrescribedRates implements ReferenceFile {

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    List<DatedRate> rates;

    /** The first day the file gives a rate for: CRA publishes none earlier. */
    public LocalDate firstDay() {
        return rates.getFirst().getFrom();
    }

    public Rate on(LocalDate day) {
        Rate rate = rates.getFirst().getRate();
        for (var dated : rates) {
            if (!dated.getFrom().isAfter(day)) {
                rate = dated.getRate();
            }
        }
        return rate;
    }

    /**
     * What's outstanding times each day's rate in effect, from the first day to the last: simple interest before the
     * year's days divide it, so a year's periods are summed exactly and divided once (exact at the working scale for
     * every rate the file gives, each a whole percent).
     */
    public WorkingMoney rateDays(Money outstanding, LocalDate from, LocalDate to) {
        WorkingMoney rateDays = WorkingMoney.ZERO;
        LocalDate start = from;
        var changes = Stream.concat(
                        rates.stream().map(DatedRate::getFrom).filter(d -> d.isAfter(from) && !d.isAfter(to)),
                        Stream.of(to.plusDays(1)))
                .toList();
        for (var next : changes) {
            long days = ChronoUnit.DAYS.between(start, next);
            rateDays = rateDays.plus(outstanding.toWorking().times(on(start)).times(days));
            start = next;
        }
        return rateDays;
    }

    /** The highest rate in effect for a quarter of the year. */
    public Rate highestIn(Year year) {
        Rate highest = on(year.atDay(1));
        for (int month = 4; month <= 10; month += 3) {
            Rate rate = on(year.atMonth(month).atDay(1));
            highest = rate.compareTo(highest) > 0 ? rate : highest;
        }
        return highest;
    }

    /** The days from the first to the last split where the rate changes, each with its rate. */
    public List<Span> spans(LocalDate from, LocalDate to) {
        var spans = new ArrayList<Span>();
        LocalDate start = from;
        var changes = Stream.concat(
                        rates.stream().map(DatedRate::getFrom).filter(d -> d.isAfter(from) && !d.isAfter(to)),
                        Stream.of(to.plusDays(1)))
                .toList();
        for (var next : changes) {
            spans.add(Span.builder()
                    .start(start)
                    .end(next.minusDays(1))
                    .rate(on(start))
                    .build());
            start = next;
        }
        return spans;
    }

    @Builder(toBuilder = true)
    public record Span(LocalDate start, LocalDate end, Rate rate) {

        public Span {
            requireNonNull(start);
            requireNonNull(end);
            requireNonNull(rate);
        }
    }

    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    public static class DatedRate {
        LocalDate from;
        Rate rate;
    }
}
