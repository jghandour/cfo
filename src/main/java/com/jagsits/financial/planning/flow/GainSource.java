package com.jagsits.financial.planning.flow;

public enum GainSource {
    /** A corporation's also brings its cash to its minimum balance or as it closes. */
    SALE,
    /** Beyond the cost base. */
    RETURN_OF_CAPITAL,
    /** Sold and bought back (gainsToRealize). */
    ON_PURPOSE,
    /** Sold below cost and switched to a similar fund at the year end (the plan's harvestLosses). */
    LOSS_HARVESTED,
    REBALANCED,
    /** Deemed sold at the owner's death (s. 70(5)). */
    DEATH;

    /**
     * The plan's own trades are scheduled; a return of capital and a death the rules bring. A gain on a sale takes the
     * sale's own origin instead, a household's and a corporation's alike (what it was sold for: a scheduled expense's
     * SCHEDULED, a fill's STRATEGY, a tax payment's TAX).
     */
    public FlowOrigin origin() {
        return switch (this) {
            case ON_PURPOSE, LOSS_HARVESTED, REBALANCED -> FlowOrigin.SCHEDULED;
            case SALE, RETURN_OF_CAPITAL, DEATH -> FlowOrigin.MANDATORY;
        };
    }
}
