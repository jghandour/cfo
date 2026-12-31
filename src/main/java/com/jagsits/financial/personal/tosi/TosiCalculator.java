package com.jagsits.financial.personal.tosi;

import com.jagsits.financial.common.reference.Calculator;

/**
 * Which of a specified individual's taxable dividends from private corporations are excluded amounts, and their split
 * income (ITA s. 120.4(1), (1.1)). It reads no tables.
 */
public interface TosiCalculator extends Calculator {
    TosiResponse calculate(TosiRequest request);
}
