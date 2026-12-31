package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

/**
 * The real estate the deceased held.
 *
 * @param assets each property the deceased held, their share of it by how it passes
 * @param gain the capital gain on it deemed sold (s. 70(5)): with a survivor, on the final return the household's tax
 *     settles; at the last death only reported, the estate paying it from what it holds
 */
@Builder(toBuilder = true)
public record RealEstateAtDeath(EstateAssets assets, Money gain) {

    static final RealEstateAtDeath NONE = RealEstateAtDeath.builder()
            .assets(EstateAssets.NONE)
            .gain(Money.ZERO)
            .build();

    public RealEstateAtDeath {
        requireNonNull(assets);
        requireNonNull(gain);
    }
}
