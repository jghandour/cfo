package com.jagsits.financial.common.id;

import static java.util.Objects.requireNonNull;

import java.util.Optional;
import lombok.Builder;

/**
 * A run of a corporation's dividend entries next to each other in a funding order, drawn as one source: its `run`th
 * (from 0) in the order.
 */
@Builder(toBuilder = true)
public record DividendRun(CorporationId corporationId, int run) implements FundingSourceId {

    public DividendRun {
        requireNonNull(corporationId);
    }

    @Override
    public String value() {
        return corporationId.value();
    }

    @Override
    public Optional<CorporationId> findCorporation() {
        return Optional.of(corporationId);
    }
}
