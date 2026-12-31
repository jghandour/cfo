package com.jagsits.financial.personal.tax;

/**
 * The T3 slip's box 18, the type of beneficiary (T4013, Box 18 – Beneficiary code), of the types a household's trust
 * pays: which decides whether the slip grosses up its dividends and gives their credit (boxes 32, 39, 50 and 51, filled
 * "if the beneficiary is an individual or a trust (other than a registered charity)").
 */
public enum BeneficiaryCode {
    /** Code 1: an individual (other than a trust). */
    INDIVIDUAL,
    /** Code 3: a corporation. */
    CORPORATION,
    /** Code 4: a trust (fiduciary, trustee, or estate). */
    TRUST;

    /** Its slip's boxes 32, 39, 50 and 51 are filled: an individual's or a trust's (T4013, boxes 32 and 50). */
    public boolean grossedUp() {
        return this != CORPORATION;
    }
}
