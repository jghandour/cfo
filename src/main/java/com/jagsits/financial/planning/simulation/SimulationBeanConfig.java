package com.jagsits.financial.planning.simulation;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.MARKET_HISTORY;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.STRESS_CASES;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.planning.projection.ProjectionBeanConfig;
import com.jagsits.financial.planning.projection.ProjectionComparator;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;

@Configuration(proxyBeanMethods = false)
@Import({CommonBeanConfig.class, ProjectionBeanConfig.class})
public class SimulationBeanConfig {

    @Bean
    StressEngine stressEngine(
            Validator validator,
            ProjectionEngine projectionEngine,
            ProjectionComparator projectionComparator,
            ReferenceData reference,
            @Value("${financial.engine-version}") String engineVersion,
            AsyncTaskExecutor parallelRuns) {
        var presets = reference.read(
                ReferenceTable.of(STRESS_CASES, FEDERAL), "planning/stress-cases.json", StressPresets.class);
        presets.file().check();
        var history = MarketHistory.of(reference.read(
                ReferenceTable.of(MARKET_HISTORY, FEDERAL),
                "planning/market-history.json",
                MarketHistory.Reference.class));
        return new DefaultStressEngine(
                validator,
                projectionEngine,
                projectionComparator,
                CaseRuns.References.builder().presets(presets).history(history).build(),
                engineVersion,
                parallelRuns);
    }

    @Bean
    StressController stressController(StressEngine stressEngine) {
        return new StressController(stressEngine);
    }
}
