package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.Undated;
import lombok.Builder;

@Builder(toBuilder = true)
record LockedInTables(
        LockedInJurisdiction jurisdiction,
        Undated<DefaultLockedInRules.Rules> rules,
        ByYear<LifMaximumRules.MaximumFormula> maximums) {

    LockedInTables {
        requireNonNull(jurisdiction);
        requireNonNull(rules);
        requireNonNull(maximums);
    }
}
