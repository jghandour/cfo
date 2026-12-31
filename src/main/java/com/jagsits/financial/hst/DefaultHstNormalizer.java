package com.jagsits.financial.hst;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

class DefaultHstNormalizer extends ValidatingNormalizer<HstRequest> implements HstNormalizer {

    DefaultHstNormalizer(Validator validator) {
        super(validator);
    }
}
