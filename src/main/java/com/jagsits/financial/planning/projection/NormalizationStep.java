package com.jagsits.financial.planning.projection;

/**
 * One part of completing a valid plan, in its place among them ({@link DefaultPlanNormalizer}): the plan as the steps
 * before it left it, with its part filled in. What it needs of an earlier step's work it reads from the plan (the
 * people's provinces, the cash-flow accounts); only what they share is in the {@link PlanCompletion}.
 */
@FunctionalInterface
interface NormalizationStep {

    ProjectionRequest complete(ProjectionRequest plan, PlanCompletion completion);
}
