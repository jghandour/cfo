package com.jagsits.financial.realty;

import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;

public interface RealPropertyNormalizer {

    RealPropertyRequest normalize(RealPropertyRequest request);
}
