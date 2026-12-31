package com.jagsits.financial.accounting.gifi;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

class DefaultGifiNormalizer extends ValidatingNormalizer<GifiRequest> implements GifiNormalizer {

    DefaultGifiNormalizer(Validator validator) {
        super(validator);
    }

    @Override
    protected GifiRequest complete(GifiRequest request) {
        return request;
    }
}
