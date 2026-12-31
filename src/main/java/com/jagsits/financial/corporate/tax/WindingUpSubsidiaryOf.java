package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import lombok.Builder;

/** A parent's wind-up's subsidiary, by its place in {@code windUp.subsidiaries}. */
@Builder(toBuilder = true)
record WindingUpSubsidiaryOf(CorporationId parent, int subsidiary) {

    WindingUpSubsidiaryOf {
        requireNonNull(parent);
    }
}
