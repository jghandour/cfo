package com.jagsits.financial.planning.stress;

/** In the order a request without cases runs them. */
public enum StressPreset {
    CRASH_AT_RETIREMENT,
    CRASH_NOW,
    LOST_DECADE,
    HIGH_INFLATION,
    STAGFLATION,
    HISTORICAL,
    LONGEVITY,
    EARLY_DEATH,
    /** The 2024 proposal, which was withdrawn. */
    CAPITAL_GAINS_TWO_THIRDS
}
