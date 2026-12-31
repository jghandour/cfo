package com.jagsits.financial.personal.benefit.cpp;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultCppEstimateNormalizer extends ValidatingNormalizer<CppEstimateRequest> implements CppEstimateNormalizer {

    private final Clock clock;

    DefaultCppEstimateNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected CppEstimateRequest complete(CppEstimateRequest request) {
        return request.findAsOfYear().isPresent() ? request : request.withAsOfYear(Year.now(clock));
    }
}
