package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultRrspNormalizer extends ValidatingNormalizer<RrspRequest> implements RrspNormalizer {

    private final Clock clock;

    DefaultRrspNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected RrspRequest complete(RrspRequest request) {
        return request.findYear().isPresent() ? request : request.withYear(Year.now(clock));
    }
}
