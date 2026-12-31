package com.jagsits.financial.common;

public enum PassesBy {
    /** Under the will submitted for probate: in the value of the estate. */
    PRIMARY_WILL,
    /** Under a will not submitted for probate (private company shares, under dual wills). */
    SECONDARY_WILL,
    /**
     * Not through the estate: a named beneficiary (RRSP, RRIF, TFSA, insurance), a joint owner by survivorship, or real
     * estate outside the deceased's province.
     */
    OUTSIDE_ESTATE
}
