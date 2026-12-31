package com.jagsits.financial.realty;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import jakarta.validation.Validator;

class DefaultLandTransferTaxNormalizer extends ValidatingNormalizer<LandTransferTaxRequest>
        implements LandTransferTaxNormalizer {

    DefaultLandTransferTaxNormalizer(Validator validator) {
        super(validator);
    }
}
