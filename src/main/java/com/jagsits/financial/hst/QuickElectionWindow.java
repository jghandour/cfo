package com.jagsits.financial.hst;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The quick method's election in the fiscal year, by fiscal months (0 to 12), resolved once from the request
 * (QuickElection.window).
 *
 * @param inEffectAtStart its day before the fiscal year's (or any, undated): it tests last fiscal year (the
 *     regulations' s. 15(3)(b))
 * @param endedBefore made before the year, an earlier year it was tested on was over the limit: not in effect at the
 *     year's start (s. 16(1)(b), 16(2)(b), (c))
 * @param from the fiscal month it takes effect in: 0 for one in effect at the year's start, on its first day, none
 *     given or an undated year
 * @param thresholdAmount the total threshold amount it's tested on (s. 2(3), 15(3))
 * @param overLimit the threshold amount over the $400,000 limit (s. 16(1)(b), (2))
 * @param byElection with a fiscal year and an election's day, each period's method is the one in effect during it
 *     (s. 17(1)); without, the business's choice
 * @param lastQuarter in effect at the start and over the limit, the fiscal quarter s. 16(2)(c) ends it with
 * @param endedWithLastYear in effect at the start and over the limit, filing annually all year: ended with last year
 *     (s. 16(2)(b))
 * @param revokedFrom the fiscal month a revocation takes effect from (ETA s. 227(3)(b))
 * @param endsWithThisYear within the limit, ended with this year by next year's threshold amount (s. 16(2)(b))
 */
@Builder(toBuilder = true)
record QuickElectionWindow(
        boolean inEffectAtStart,
        boolean endedBefore,
        int from,
        Money thresholdAmount,
        boolean overLimit,
        boolean byElection,
        @Nullable Integer lastQuarter,
        boolean endedWithLastYear,
        @Nullable Integer revokedFrom,
        boolean endsWithThisYear) {

    static final int MONTHS = FiscalCalendar.MONTHS_A_QUARTER * FiscalCalendar.QUARTERS;

    QuickElectionWindow {
        requireNonNull(thresholdAmount);
    }

    Optional<Integer> findLastQuarter() {
        return Optional.ofNullable(lastQuarter);
    }

    Optional<Integer> findRevokedFrom() {
        return Optional.ofNullable(revokedFrom);
    }

    /** Ends with a quarter of the year by s. 16(2)(c). */
    boolean ceases() {
        return lastQuarter != null;
    }

    /** The fiscal month s. 16(2) ends it after. */
    int ceasesAfter() {
        return lastQuarter == null ? MONTHS : FiscalCalendar.MONTHS_A_QUARTER * lastQuarter;
    }

    /** The fiscal month it covers the year to, by s. 16(2) or a revocation, whichever is first. */
    int to() {
        return Math.min(ceasesAfter(), revokedFrom == null ? MONTHS : revokedFrom);
    }
}
