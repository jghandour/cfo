package com.jagsits.financial.planning.property;

import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Growth;

class DefaultPropertyNormalizer implements PropertyNormalizer {

    @Override
    public Property normalize(Property property, Assumptions assumptions) {
        return property.toBuilder()
                // Shelter-cost growth for a principal residence (projection assumption guidelines), inflation
                // otherwise.
                .growth(property.findGrowth()
                        .orElseGet(() -> property.isPrincipalResidence()
                                ? Growth.Shelter.builder().build()
                                : Growth.inflation())
                        .normalized())
                .adjustedCostBase(property.findAdjustedCostBase().orElse(property.getValue()))
                .build();
    }
}
