package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

class DefaultOasEstimateNormalizer extends ValidatingNormalizer<OasEstimateRequest> implements OasEstimateNormalizer {

    DefaultOasEstimateNormalizer(Validator validator) {
        super(validator);
    }
}
