package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultTfsaNormalizer extends ValidatingNormalizer<TfsaRequest> implements TfsaNormalizer {

    private final Clock clock;

    DefaultTfsaNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected TfsaRequest complete(TfsaRequest request) {
        return request.findYear().isPresent() ? request : request.withYear(Year.now(clock));
    }
}
