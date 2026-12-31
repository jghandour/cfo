package com.jagsits.financial.estate;

/** Who takes a deceased's property as a consequence of the death: property at death's and shares at death's. */
public enum PassesTo {
    /** The estate, or anyone other than the spouse. */
    ESTATE,
    /** The spouse: by the will, or an RRSP's or a RRIF's as the beneficiary named in it. */
    SPOUSE,
    /**
     * A trust for the spouse created by the will, as s. 70(6)(b) describes it. An RRSP, a RRIF or a TFSA passing to it
     * is the estate's case: the trust is no one's spouse or survivor (s. 146(1) "refund of premiums", 146.2(1)).
     */
    SPOUSE_TRUST,
    /**
     * The spouse as the RRIF's successor annuitant or the TFSA's successor holder: the plan goes on with them as its
     * annuitant or holder.
     */
    SUCCESSOR,
    /**
     * A child or grandchild property at death's {@code childrenOrGrandchildren} lists: if financially dependent (s.
     * 146(1.1)), an RRSP or RRIF paid to them is a refund of premiums (s. 146(1)(b)) or designated benefit (s.
     * 146.3(1)(b)).
     */
    CHILD_OR_GRANDCHILD
}
