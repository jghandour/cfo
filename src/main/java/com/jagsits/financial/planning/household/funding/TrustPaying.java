package com.jagsits.financial.planning.household.funding;

import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.util.List;

/**
 * What a trust pays of the dividends it receives, decided in one place, the T3's: the household books what it pays as
 * the funding draws on its classes, and the trust's return reads the same payouts.
 */
public interface TrustPaying {

    TrustPaying NONE = (_, _, _) -> List.of();

    /**
     * The trust's payouts of the year through the day, with these funding receipts of this round so far: the year's
     * other receipts as known, its later ones as the last round drew them.
     */
    List<TrustPayout> paid(TrustId trust, LocalDate through, List<TrustReceipt> funding);
}
