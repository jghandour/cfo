package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import java.util.List;
import java.util.function.IntSupplier;

interface CandidateRun {

    /**
     * {@code lanes}: how many runs it may make at once, its current share of the cores.
     */
    Trial run(List<Integer> choices, Variant variant, IntSupplier lanes);

    /** Called on the search thread after {@code run} or {@code best} returns its trial, to warm subsequent steps. */
    default void observed(Trial best) {}
}
