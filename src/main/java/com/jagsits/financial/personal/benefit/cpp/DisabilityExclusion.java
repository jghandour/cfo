package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Objects.requireNonNull;

import java.time.YearMonth;
import lombok.Builder;

/**
 * A disability pension payable from {@code firstPayable} to {@code lastPayable}: the months after the one deemed
 * disabled ({@code from}) to the last are those it excludes from the contributory period (s. 49(c)).
 *
 * @param onset the month s. 51.3 deems for s. 51.1 and 51.2, regardless of when the application was made
 */
@Builder(toBuilder = true)
record DisabilityExclusion(YearMonth from, YearMonth firstPayable, YearMonth lastPayable, YearMonth onset) {

    DisabilityExclusion {
        requireNonNull(from);
        requireNonNull(firstPayable);
        requireNonNull(lastPayable);
        requireNonNull(onset);
    }

    boolean excludes(YearMonth month) {
        return month.isAfter(from) && !month.isAfter(lastPayable);
    }
}
