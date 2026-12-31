package com.jagsits.financial.planning.insurance;

import com.jagsits.financial.planning.common.Normalized;
import java.time.Year;

public interface LifeInsuranceNormalizer {

    Normalized<LifeInsurancePolicy> normalize(LifeInsurancePolicy policy, Year startYear);
}
