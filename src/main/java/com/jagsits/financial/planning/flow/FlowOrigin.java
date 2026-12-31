package com.jagsits.financial.planning.flow;

public enum FlowOrigin {
    /** Entered in the plan: budget items, incomes, premiums. */
    SCHEDULED,
    /** Required by the plan's rules: benefits, a death benefit, RRIF minimums, rollovers at death, distributions. */
    MANDATORY,
    /** Funding and fills, LIF maximums, unlocking. */
    STRATEGY,
    /** Instalments, balances owing and refunds, withholding. */
    TAX
}
