package com.jagsits.financial.planning.optimization;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * A decision whose values lie on a line (an amount, a share): with a step, a search also tries the multiples of it
 * between the best listed value's neighbours (SteppedSearch). A choice past {@link #size()} is one of them: the step
 * times the choice less size() less one.
 */
sealed interface SteppedVariable extends DecisionVariable
        permits IncomeFloor, IncomeCeiling, PensionSplitShare, SharesRolloverElection, SalaryDividendMix {

    /** None: the values listed alone. */
    Optional<BigDecimal> findStep();

    @JsonIgnore
    default BigDecimal getStep() {
        return findStep().orElseThrow(() -> new IllegalStateException("No step: the values listed alone"));
    }

    @Override
    default Optional<SteppedVariable> findStepped() {
        return findStep().map(_ -> this);
    }

    /**
     * Where the choice lies on the line: a value listed or a multiple of the step; for 0, the plan's own where it has
     * a value (none for a rule or a table's figure).
     */
    Optional<BigDecimal> position(ProjectionRequest plan, int choice);

    default int stepped(long multiple) {
        return Math.toIntExact(size() + 1 + multiple);
    }

    default int multiple(int choice) {
        return choice - size() - 1;
    }

    default boolean isStepped(int choice) {
        return choice > size();
    }
}
