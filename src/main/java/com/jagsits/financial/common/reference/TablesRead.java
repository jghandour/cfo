package com.jagsits.financial.common.reference;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * The tables a year's books read, kept as their flows are booked: each distinct set once (a calculator's year's tables
 * are one instance, shared by its flows), none of the empty ones most flows carry (an amount the plan gives), for the
 * projection to sum once ({@link TablesUsed#summing}).
 */
public final class TablesRead {

    private final Set<TablesUsed> read = Collections.newSetFromMap(new IdentityHashMap<>());

    public void add(TablesUsed tables) {
        if (!tables.isEmpty()) {
            read.add(tables);
        }
    }

    public List<TablesUsed> read() {
        return List.copyOf(read);
    }
}
