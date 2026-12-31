package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Factor;

/**
 * A reference table whose amounts grow with an index (prices or wages) in the years after it was published for: each
 * year's from the published amounts before rounding, times the index's growth since, made money once by the table's
 * own rule ({@link IndexedByYear}).
 */
public interface Indexable<T> {

    /**
     * The table a year uses: the amounts the published ones were rounded from (the published ones where the table
     * doesn't give them) times {@code factor}, the index's growth since the table's year as the statute counts it, each
     * worked unrounded and made money once as its rule rounds it. {@code Factor.ONE} gives the published table back.
     */
    T indexed(Factor factor);

    /**
     * The same, given the year before's as it was used, where the table's rule holds an amount to it (the YMPE never
     * less than last year's, CPP Act s. 18(3)).
     */
    default T indexed(Factor factor, T yearBefore) {
        return indexed(factor);
    }

    Factor yearlyFactor(Factor ratio);
}
