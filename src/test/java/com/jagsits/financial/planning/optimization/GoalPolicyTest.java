package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.projection.RunInputs.EstateObjective;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class GoalPolicyTest implements WithAssertions {

    @Test
    void everyGoalMapsToItsEstateObjective() {
        assertThat(Goal.MOST_TO_HEIRS.estateObjective()).isEqualTo(EstateObjective.MOST_TO_HEIRS);
        assertThat(Goal.LATEST_SHORTFALL.estateObjective()).isEqualTo(EstateObjective.MOST_TO_HEIRS);
        assertThat(Goal.HIGHEST_SPENDING.estateObjective()).isEqualTo(EstateObjective.MOST_TO_HEIRS);
        assertThat(Goal.MOST_TO_ESTATE.estateObjective()).isEqualTo(EstateObjective.MOST_TO_ESTATE);
        assertThat(Goal.EARLIEST_RETIREMENT.estateObjective()).isEqualTo(EstateObjective.MOST_TO_ESTATE);
        assertThat(Goal.LEAST_TAX.estateObjective()).isEqualTo(EstateObjective.LEAST_TAX);
    }
}
