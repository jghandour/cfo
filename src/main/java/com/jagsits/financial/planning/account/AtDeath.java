package com.jagsits.financial.planning.account;

public enum AtDeath {
    /** To a joint owner who survives, else to the surviving spouse. */
    PASSES,
    /** Taxed as sold (s. 70(5)), but for the share that rolls over at cost to a surviving spouse (s. 70(6)). */
    DEEMED_SOLD,
    SUCCESSOR_HOLDER,
    /** Else its balance is income on the final return. */
    ROLLED_OVER
}
