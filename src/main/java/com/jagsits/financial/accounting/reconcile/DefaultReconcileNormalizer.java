package com.jagsits.financial.accounting.reconcile;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultReconcileNormalizer extends ValidatingNormalizer<ReconcileRequest> implements ReconcileNormalizer {

    private final Clock clock;

    DefaultReconcileNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected ReconcileRequest complete(ReconcileRequest request) {
        var taxReturn = request.getTaxReturn();
        if (taxReturn == null || taxReturn.findYear().isPresent()) {
            return request;
        }
        return request.withTaxReturn(taxReturn.withYear(Year.now(clock)));
    }
}
