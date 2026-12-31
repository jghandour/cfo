package com.jagsits.financial.planning.insurance;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.planning.common.Normalized;
import java.time.Year;
import java.util.List;

class DefaultLifeInsuranceNormalizer implements LifeInsuranceNormalizer {

    @Override
    public Normalized<LifeInsurancePolicy> normalize(LifeInsurancePolicy policy, Year startYear) {
        var normalized = policy.findBeneficiaryId().isPresent()
                ? policy
                : policy.toBuilder().beneficiaryId(policy.getOwnerId()).build();
        var nil = normalized.findWithNilCashValue();
        if (policy.getOwnerId().findCorporation().isEmpty() || nil.isEmpty()) {
            return Normalized.of(normalized);
        }
        var assumed = Warning.of(
                startYear,
                "CASH_VALUE_NOT_GIVEN",
                List.of(policy.getId()),
                String.format(
                        "%s is a corporation's permanent policy with no cash values by year: the insured's shares are valued at "
                                + "their death with it at nil (s. 70(5.3)), and its CDA credit uses its one ACB. Give the "
                                + "illustration's values.",
                        policy.displayName()));
        return Normalized.<LifeInsurancePolicy>builder()
                .value(nil.get())
                .added(List.of(assumed))
                .build();
    }
}
