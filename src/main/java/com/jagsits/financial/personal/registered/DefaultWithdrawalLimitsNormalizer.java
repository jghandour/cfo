package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultWithdrawalLimitsNormalizer extends ValidatingNormalizer<WithdrawalLimitsRequest>
        implements WithdrawalLimitsNormalizer {

    private final Clock clock;

    DefaultWithdrawalLimitsNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected WithdrawalLimitsRequest complete(WithdrawalLimitsRequest request) {
        return request.findYear().isPresent()
                ? request
                : request.toBuilder().year(Year.now(clock)).build();
    }
}
