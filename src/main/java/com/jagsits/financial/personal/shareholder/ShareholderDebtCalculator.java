package com.jagsits.financial.personal.shareholder;

import com.jagsits.financial.common.reference.Calculator;

/**
 * A shareholder's debt to their corporation over a run of days (ITA s. 15(2), (2.6), (9), 20(1)(j), 80.4(2), (3)(b)),
 * from the prescribed rates (Reg. 4301(c)).
 */
public interface ShareholderDebtCalculator extends Calculator {
    ShareholderDebtResponse calculate(ShareholderDebtRequest request);
}
