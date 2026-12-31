package com.jagsits.financial.common;

/** A CCPC pays eligible dividends out of its GRIP; others are non-eligible (T5 box 24 and box 10). */
public enum DividendType {
    /** A capital dividend, paid from the corporation's capital dividend account: not taxable (no T5 box). */
    CAPITAL,
    ELIGIBLE,
    NON_ELIGIBLE
}
