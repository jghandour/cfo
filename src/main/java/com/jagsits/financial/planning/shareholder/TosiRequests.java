package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.personal.tosi.TosiRequest;

/** Single {@code *Requests} seam for building {@link TosiRequest}s in {@code planning.shareholder}. */
final class TosiRequests {

    private TosiRequests() {}

    static TosiRequest.TosiRequestBuilder builder() {
        return TosiRequest.builder();
    }
}
