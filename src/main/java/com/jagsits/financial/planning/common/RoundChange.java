package com.jagsits.financial.planning.common;

import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import java.time.Year;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;

/**
 * What a round of running the plan changed for the next (a payment capped lower, a draw limit tightened, an excess
 * dividend elected): the largest amount, and the years it changed.
 */
@Builder(toBuilder = true)
public record RoundChange(Money largest, List<Year> years) {

    public static final RoundChange NONE =
            RoundChange.builder().largest(Money.ZERO).years(List.of()).build();

    public RoundChange {
        requireNonNull(largest);
        years = List.copyOf(years);
    }

    public static RoundChange of(Year year, Money amount) {
        return RoundChange.builder().largest(amount).years(List.of(year)).build();
    }

    public RoundChange plus(RoundChange other) {
        return RoundChange.builder()
                .largest(largest.max(other.largest))
                .years(Stream.concat(years.stream(), other.years.stream())
                        .distinct()
                        .sorted()
                        .toList())
                .build();
    }

    public Year firstYear() {
        return years.stream().min(naturalOrder()).orElseThrow();
    }
}
