package com.jagsits.financial.app;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

/** What each amount a type holds is, by its path in the JSON: the MCP server's results and the sources endpoint's. */
public interface AmountPaths {

    /**
     * Each amount's path and sources ("people.*.tax.netIncome": T1 23600, Net income), in the JSON's order: a list's
     * items are {@code []}, a map's values {@code .*}, a polymorphic part's each type in parentheses
     * ({@code provincial(<province>)}). A path reached twice keeps its first. An amount in a record with no sources of its own takes those of the field that
     * holds the record (a notional account's, one record for four accounts), and the holder isn't a line of its own.
     */
    Map<String, List<AmountSource>> of(Type type);
}
