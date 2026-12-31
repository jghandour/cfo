package com.jagsits.financial.hst;

import com.jagsits.financial.common.reference.Calculator;

public interface HstCalculator extends Calculator {
    HstComparison compare(HstRequest request);
}
