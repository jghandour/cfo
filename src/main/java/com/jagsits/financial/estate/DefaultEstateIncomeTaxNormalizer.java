package com.jagsits.financial.estate;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultEstateIncomeTaxNormalizer extends ValidatingNormalizer<EstateIncomeTaxRequest>
        implements EstateIncomeTaxNormalizer {

    private final Clock clock;

    DefaultEstateIncomeTaxNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected EstateIncomeTaxRequest complete(EstateIncomeTaxRequest request) {
        return request.withYear(request.findYear().orElseGet(() -> Year.now(clock)));
    }
}
