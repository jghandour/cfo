package com.jagsits.financial.planning.simulation;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.simulation.StressEngine.CaseRun;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.stress.StressPreset;
import java.time.Year;
import java.util.List;
import lombok.Builder;

/** A case's runs ({@link StressCase#runs}) and their inputs to the projection. */
final class CaseRuns {

    private CaseRuns() {}

    @Builder(toBuilder = true)
    record References(Undated<StressPresets> presets, MarketHistory history) {

        References {
            requireNonNull(presets);
            requireNonNull(history);
        }
    }

    static List<CaseRun> of(StressCase stressCase, References references, List<Taxpayer> taxpayers, Year startYear) {
        var context = PlanContext.builder()
                .references(references)
                .taxpayers(taxpayers)
                .startYear(startYear)
                .build();
        return stressCase.runs(context).stream()
                .map(run -> CaseRun.builder().stressCase(stressCase).run(run).build())
                .toList();
    }

    static RunInputs inputs(StressCase.Run run) {
        return RunInputs.builder()
                .market(run.market())
                .lifeExpectancies(run.lifeExpectancies())
                .lawChanges(run.lawChanges())
                .build();
    }

    @Builder(toBuilder = true)
    private record PlanContext(References references, List<Taxpayer> taxpayers, Year startYear)
            implements StressCase.Context {

        private PlanContext {
            requireNonNull(references);
            taxpayers = List.copyOf(taxpayers);
            requireNonNull(startYear);
        }

        @Override
        public StressCase preset(StressPreset preset) {
            return references.presets().file().get(preset);
        }

        @Override
        public TablesUsed presetsUsed() {
            return references.presets().used();
        }

        @Override
        public StressCase.History history() {
            return references.history();
        }
    }
}
