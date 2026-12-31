package com.jagsits.financial.capital;

import com.jagsits.financial.common.reference.Calculator;

/**
 * Capital property's loss rules for people and corporations alike: a person's superficial loss (s. 54, 40(2)(g)(i))
 * and what it adds to the substituted property's cost (s. 53(1)(f)), a corporation's loss suspended until the
 * substituted property is gone (s. 40(3.3), (3.4)), among affiliated persons (s. 251.1).
 */
public interface CapitalPropertyCalculator extends Calculator {

    CapitalPropertyResponse calculate(CapitalPropertyRequest request);
}
