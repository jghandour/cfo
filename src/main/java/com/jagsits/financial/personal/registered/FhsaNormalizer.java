package com.jagsits.financial.personal.registered;

import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;

public interface FhsaNormalizer {

    FhsaRequest normalize(FhsaRequest request);
}
