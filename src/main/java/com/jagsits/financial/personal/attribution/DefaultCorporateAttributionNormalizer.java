package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

/** Nothing to fill in: validation only. */
class DefaultCorporateAttributionNormalizer extends ValidatingNormalizer<CorporateAttributionRequest>
        implements CorporateAttributionNormalizer {

    DefaultCorporateAttributionNormalizer(Validator validator) {
        super(validator);
    }
}
