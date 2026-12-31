package com.jagsits.financial.planning.property;

import com.jagsits.financial.planning.common.Assumptions;

public interface PropertyNormalizer {

    Property normalize(Property property, Assumptions assumptions);
}
