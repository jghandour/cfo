package com.jagsits.financial.common.reference;

/** Every calculator, for a constraint on a request to find the one whose tables its years are read from. */
public interface Calculators {

    Calculator of(Class<? extends Calculator> type);
}
