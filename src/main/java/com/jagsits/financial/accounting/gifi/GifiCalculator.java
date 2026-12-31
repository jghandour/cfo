package com.jagsits.financial.accounting.gifi;

import com.jagsits.financial.common.reference.Calculator;

/**
 * Maps cent-exact corporate books to balanced whole-dollar GIFI Schedules 100 and 125.
 */
public interface GifiCalculator extends Calculator {

    GifiResponse generate(GifiRequest request);
}
