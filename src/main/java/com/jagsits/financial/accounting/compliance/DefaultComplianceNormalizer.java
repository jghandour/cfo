package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;

class DefaultComplianceNormalizer extends ValidatingNormalizer<ComplianceRequest> implements ComplianceNormalizer {

    DefaultComplianceNormalizer(Validator validator) {
        super(validator);
    }

    @Override
    protected ComplianceRequest complete(ComplianceRequest request) {
        return request;
    }
}
