package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.budget.Budget;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.Normalized;
import jakarta.validation.Validator;
import java.time.Year;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface PlanNormalizer {

    /**
     * The plan as entered, its start date and ids resolved, checked against every constraint: once a request, where it
     * comes in (its entry point's); the plans the engine makes from it aren't checked again.
     *
     * @throws com.jagsits.financial.common.validation.InvalidRequestException if it breaks any
     */
    void validate(ProjectionRequest request);

    /**
     * A validator for a request that holds parts of a plan (a search's variables name its people), with the plan's ids
     * as its validators' payload, which a {@code @PlanReference} reads. The plan may be missing or incomplete: its ids
     * are those it has.
     */
    Validator validator(@Nullable ProjectionRequest plan);

    /** The plan completed with its defaults; not validated (its entry point has). */
    Normalized<ProjectionRequest> normalize(ProjectionRequest request);

    TablesUsed defaultsTablesUsed(ProjectionRequest entered, Year startYear);

    /**
     * Expenses a run adds to a normalized plan's budget (its decisions' addedExpenses), completed as the plan's own
     * are, in a budget of their own with the plan's settings. The engine makes them, so they aren't validated.
     */
    Budget added(ProjectionRequest normalized, List<Expense> expenses);
}
