package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigInteger;
import java.util.List;
import org.jspecify.annotations.Nullable;

interface SearchMethod {

    BigInteger GRID_LIMIT = BigInteger.valueOf(256);
    int AUTO_MULTI_START_THRESHOLD = 4;
    int AUTO_MULTI_START_COUNT = 3;

    /**
     * {@code starts}: explicit random-start count when given, otherwise chosen automatically (1 when any variable
     * already starts searches or fewer than 4 variables are varied, else 3).
     * {@code plan}: where its own values lie, between which a stepped variable's are tried.
     */
    static SearchMethod of(List<DecisionVariable> variables, @Nullable Integer starts, ProjectionRequest plan) {
        int resolved = starts != null ? starts : defaultStarts(variables);
        SearchMethod listed = GridSearch.size(variables).compareTo(GRID_LIMIT) <= 0
                ? new GridSearch(variables)
                : new CoordinateSearch(variables, resolved);
        return SteppedSearch.anyStepped(variables) ? new SteppedSearch(listed, variables, plan) : listed;
    }

    static int defaultStarts(List<DecisionVariable> variables) {
        boolean hasVariableStarts = variables.stream().anyMatch(DecisionVariable::startsSearches);
        if (hasVariableStarts || variables.size() < AUTO_MULTI_START_THRESHOLD) {
            return 1;
        }
        return AUTO_MULTI_START_COUNT;
    }

    void search(Trials trials);

    boolean everyCombination();

    /**
     * The most sets of choices it projects; not counting their runs under the stress cases or the highest spending's
     * guesses.
     */
    long mostRuns();
}
