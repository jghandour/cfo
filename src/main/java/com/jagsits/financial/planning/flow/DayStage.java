package com.jagsits.financial.planning.flow;

/**
 * Where a flow falls among its owner's flows on the same day: what comes in, then what goes out, then moves between the
 * owner's own accounts (so a transfer moves what's left).
 */
public enum DayStage {
    IN,
    OUT,
    MOVE
}
