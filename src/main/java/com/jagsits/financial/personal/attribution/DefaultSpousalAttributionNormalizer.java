package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

class DefaultSpousalAttributionNormalizer extends ValidatingNormalizer<SpousalAttributionRequest>
        implements SpousalAttributionNormalizer {

    DefaultSpousalAttributionNormalizer(Validator validator) {
        super(validator);
    }

    @Override
    protected SpousalAttributionRequest complete(SpousalAttributionRequest request) {
        return request.completed();
    }
}
