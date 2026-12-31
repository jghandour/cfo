package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultCorporateTaxNormalizer extends ValidatingNormalizer<CorporateTaxRequest>
        implements CorporateTaxNormalizer {

    private final Clock clock;

    DefaultCorporateTaxNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected CorporateTaxRequest complete(CorporateTaxRequest request) {
        return request.findYear().isPresent() ? request : request.withYear(Year.now(clock));
    }
}
