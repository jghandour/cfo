package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.YearMonth;

class DefaultGisNormalizer extends ValidatingNormalizer<GisRequest> implements GisNormalizer {

    private final Clock clock;

    DefaultGisNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected GisRequest complete(GisRequest request) {
        return request.findMonth().isPresent() || request.findYear().isPresent()
                ? request
                : request.withMonth(YearMonth.now(clock));
    }
}
