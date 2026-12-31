package com.jagsits.financial.personal.shareholder;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

/** Nothing to fill in: validation only. */
class DefaultShareholderDebtNormalizer extends ValidatingNormalizer<ShareholderDebtRequest>
        implements ShareholderDebtNormalizer {

    DefaultShareholderDebtNormalizer(Validator validator) {
        super(validator);
    }
}
