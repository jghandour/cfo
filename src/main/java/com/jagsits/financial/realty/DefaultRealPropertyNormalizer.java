package com.jagsits.financial.realty;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import jakarta.validation.Validator;

class DefaultRealPropertyNormalizer extends ValidatingNormalizer<RealPropertyRequest>
        implements RealPropertyNormalizer {

    DefaultRealPropertyNormalizer(Validator validator) {
        super(validator);
    }
}
