package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.corporation.model.Associations;

/**
 * Runs a plan: dates the request (normalized, its calendar and events known), collects each vertical's flows (a
 * {@link FlowContributor} each) and what else the run needs (TOSI, the household's tax, property values), runs the
 * household and the corporations year by year until the corporations pay what's asked of them ({@link PaymentRounds};
 * the accounts settle tax at each year end through {@link HouseholdTax}), then works out the freezes, the shares at the
 * last death and the estates ({@link PlanEstates}), and the trusts' years (TrustProjector). Stateless: each call's
 * run holds its own state.
 */
public interface PlanProjection {

    /** The plan normalized and dated: its calendar, market, drawdown policy and events known. */
    DatedPlan dated(ProjectionRequest request, RunInputs inputs);

    /** The plan's corporations' association each year. */
    Associations associations(DatedPlan plan);

    ProjectedPlan projected(ProjectionRequest request, RunInputs inputs);

    /**
     * Every table a run read: its flows' and checks', each year's tax and contribution room ({@code taxTables}), the
     * shares and freezes at death, the incomes' checks and the defaults filled in: those {@code entered} leaves out,
     * the plan as entered with the run's calendar answers ({@link Decisions#decided(ProjectionRequest)}).
     */
    TablesUsed tablesUsed(ProjectionRequest entered, ProjectedPlan projected, TablesUsed taxTables);
}
