package com.jagsits.financial.common;

/**
 * An amount or a choice the law leaves to the taxpayer ("such part as the corporation claims", "elects in prescribed
 * manner"): a request field, given by the request or chosen by an {@link OptimizingCalculator}'s policy.
 */
public interface Election<Q> {

    /** The form line or the statute it's named after: "T2 Schedule 1 line 407". */
    String formLine();

    /** Given, or one the request can't reach (nothing to elect on): the pure calculator then needs nothing. */
    boolean given(Q request);
}
