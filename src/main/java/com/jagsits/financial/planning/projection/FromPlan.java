package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoices;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoicesRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.CalculatorRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.time.Year;
import java.util.List;
import java.util.Map;

/**
 * What the pages take from a plan: the calculators' requests filled in from it (Fill from plan) and its income bands'
 * fill targets. The requests' and answers' types stay {@link ProjectionEngine}'s, whose names the API's schemas carry.
 */
public interface FromPlan {

    /**
     * What the plan says, as the calculators take it; for a year, the plan projected and the year's tax requests.
     *
     * @throws InvalidRequestException if the plan breaks a constraint (its errors under plan) or the year isn't one of
     *                                 its own
     */
    default CalculatorRequests calculatorRequests(FromPlanRequest request) {
        return calculatorRequests(request, RunInputs.PLAN);
    }

    /**
     * As {@link #calculatorRequests(FromPlanRequest)}, a year's requests from a run with these inputs (a stress case's
     * market or lives). Not under changes to the law: a request takes them only from the projection, never from JSON
     * (the personal tax, corporate tax and shares at death requests' lawChanges), so one written for a page would
     * reopen under the law as it stands.
     *
     * @throws IllegalArgumentException if the inputs change the law
     */
    CalculatorRequests calculatorRequests(FromPlanRequest request, RunInputs inputs);

    /**
     * As {@link #calculatorRequests(FromPlanRequest, RunInputs)} for each of the plan's years, in order, from one run:
     * every year's requests without projecting the plan again for each.
     *
     * @throws IllegalArgumentException if the inputs change the law
     * @throws InvalidRequestException  if the plan breaks a constraint (its errors under plan)
     */
    Map<Year, CalculatorRequests> calculatorRequestsOfEachYear(ProjectionRequest plan, RunInputs inputs);

    /**
     * Each year with corporations, its corporations' requests as filed in chronological order, from one run under the
     * plan: the requests their rows report (each closing corporation's wind-up gone, what it passed given on its parent
     * as received; a calendar year in which a corporation closes two taxation years holds both requests), where
     * {@link #calculatorRequestsOfEachYear} gives the year as asked, its wind-ups in it.
     *
     * @throws InvalidRequestException if the plan breaks a constraint (its errors under plan)
     */
    Map<Year, List<CorporateTaxRequest>> corporateTaxRequestsAsFiled(ProjectionRequest plan);

    /**
     * The incomes worth holding each band to (the marginal rates' fill targets): its person's (each taxpayer's, for a
     * band of the household's) where they live and at their age on the day it starts (the plan's start, for one that
     * starts before it or names no start), in the plan's first year, whose dollars a plan's amounts are.
     *
     * @throws InvalidRequestException if the plan breaks a constraint (its errors under plan) or a band names what
     *                                 isn't in it
     */
    BandChoices bandChoices(BandChoicesRequest request);
}
