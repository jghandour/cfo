package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;

/**
 * Pooled with their others of each security ({@link Portfolio#averageIdentical}). A whole portfolio is its one owner's.
 */
public interface PooledHoldings {

    Portfolio portfolio();

    Money valueAt(int index);

    Money costBaseAt(int index);

    void setCostBaseAt(int index, Money cost);
}
