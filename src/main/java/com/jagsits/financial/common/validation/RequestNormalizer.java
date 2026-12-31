package com.jagsits.financial.common.validation;

/**
 * A calculator's request made ready to calculate: completed where validation needs it, then validated. The edges (its
 * endpoint and MCP tool) call it before the calculator, which takes a request that has been through it.
 */
public interface RequestNormalizer<Q> {

    Q normalize(Q request);
}
