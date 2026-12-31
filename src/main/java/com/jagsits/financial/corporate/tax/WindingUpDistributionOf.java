package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import lombok.Builder;

/** A wind-up's shares distributed in kind, by its place in {@code windUp.sharesDistributed}. */
@Builder(toBuilder = true)
record WindingUpDistributionOf(CorporationId corporation, int distribution) {

    WindingUpDistributionOf {
        requireNonNull(corporation);
    }
}
