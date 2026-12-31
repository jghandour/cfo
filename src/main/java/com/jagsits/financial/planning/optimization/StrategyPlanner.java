package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.optimization.StrategyChoice.Preset;
import com.jagsits.financial.planning.projection.ProjectionRequest;

public interface StrategyPlanner {

    Preset preset(ProjectionRequest plan, Strategy strategy);
}
