package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PathMarket;
import java.time.Year;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A run's market from the plan's assumptions and its calendar (a stress case's path follows the run's deaths). Beside
 * the {@link Timeline} it reads: planning.common, where markets are, is read by this package. A stress case's is a
 * value, so a search's runs of one plan under equal cases share its preparation (PreparedPlans).
 */
@FunctionalInterface
public interface Markets {

    Markets ASSUMED = (assumptions, timeline) -> Market.constant(assumptions, timeline.getStartYear());

    Market of(Assumptions assumptions, Timeline timeline);

    /**
     * Key identifying this market's inflation sequence alone (ignoring investment excess returns): runs with the same
     * inflation key share inflation-only preparation (budgets, incomes, pensions, property values) in PreparedPlans.
     */
    default Object inflationKey() {
        return this;
    }

    /**
     * The first calendar year in which this market may differ from {@link #ASSUMED}, or {@code null} if it is
     * {@link #ASSUMED} or may differ from the plan's start year.
     */
    default @Nullable Year divergesFromAssumedAt(Timeline timeline) {
        return null;
    }

    static Markets path(Map<Year, Rate> inflation, Map<Year, Rate> excessReturns) {
        return (assumptions, timeline) -> PathMarket.of(assumptions, timeline.getStartYear(), inflation, excessReturns);
    }
}
