package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

@Builder(toBuilder = true)
record ResidenceCosts(Money rent, Money propertyTax) {

    ResidenceCosts {
        requireNonNull(rent);
        requireNonNull(propertyTax);
    }

    boolean isNone() {
        return rent.isZero() && propertyTax.isZero();
    }
}
