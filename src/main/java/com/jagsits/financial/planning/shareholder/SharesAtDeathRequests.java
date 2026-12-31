package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;

/**
 * Single seam in {@code planning} for constructing {@link SharesAtDeathRequest} values for first-death rollovers and
 * last-death wind-ups / redemptions.
 */
final class SharesAtDeathRequests {

    private SharesAtDeathRequests() {}

    static SharesAtDeathRequest.SharesAtDeathRequestBuilder builder() {
        return SharesAtDeathRequest.builder();
    }
}
