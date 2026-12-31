package com.jagsits.financial.personal.registered;

import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;

public interface RespNormalizer {

    RespRequest normalize(RespRequest request);
}
