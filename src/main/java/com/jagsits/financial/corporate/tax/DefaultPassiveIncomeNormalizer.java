package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.corporate.tax.PassiveIncomePlanner.PassiveIncomeRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultPassiveIncomeNormalizer extends ValidatingNormalizer<PassiveIncomeRequest>
        implements PassiveIncomeNormalizer {

    private final Clock clock;

    DefaultPassiveIncomeNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected PassiveIncomeRequest complete(PassiveIncomeRequest request) {
        return request.withYear(request.findYear().orElseGet(() -> Year.now(clock)));
    }
}
