package com.jagsits.financial.estate;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultSharesAtDeathNormalizer extends ValidatingNormalizer<SharesAtDeathRequest>
        implements SharesAtDeathNormalizer {

    private final Clock clock;

    DefaultSharesAtDeathNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    @SuppressWarnings("ConstantValue")
    protected SharesAtDeathRequest complete(SharesAtDeathRequest request) {
        Year year = request.findYear().orElseGet(() -> Year.now(clock));
        var completed = request.withYear(year);
        var finalReturns = completed.getFinalReturns();
        if (finalReturns != null) {
            var people = finalReturns.getPeople() == null
                    ? finalReturns.getPeople()
                    : finalReturns.getPeople().stream()
                            .map(p -> p == null ? p : p.withAgeIn(year))
                            .toList();
            completed = completed.withFinalReturns(finalReturns
                    .withYear(year)
                    .withInflationRate(completed.getInflationRate())
                    .withPrices(completed.findPrices().orElse(null))
                    .withLawChanges(completed.getLawChanges())
                    .withPeople(people));
        }
        return completed;
    }
}
