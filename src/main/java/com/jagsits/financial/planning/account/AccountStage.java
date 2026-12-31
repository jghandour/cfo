package com.jagsits.financial.planning.account;

/** A kind that never converts stays ENTERED. */
public enum AccountStage {
    ENTERED,
    /** Converts on this year's December 31: what was entered until then. */
    CONVERTING,
    CONVERTED;

    public boolean isConverted() {
        return this == CONVERTED;
    }
}
