package com.jagsits.financial.estate;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

class DefaultProbateNormalizer extends ValidatingNormalizer<ProbateCalculator.ProbateRequest>
        implements ProbateNormalizer {

    DefaultProbateNormalizer(Validator validator) {
        super(validator);
    }
}
