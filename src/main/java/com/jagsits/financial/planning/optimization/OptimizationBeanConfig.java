package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.personal.registered.RegisteredBeanConfig;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.planning.person.PensionRules;
import com.jagsits.financial.planning.projection.ProjectionBeanConfig;
import com.jagsits.financial.planning.projection.ProjectionComparator;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.simulation.SimulationBeanConfig;
import com.jagsits.financial.planning.simulation.StressEngine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;

@Configuration(proxyBeanMethods = false)
@Import({
    CommonBeanConfig.class,
    ProjectionBeanConfig.class,
    SimulationBeanConfig.class,
    TaxBeanConfig.class,
    RegisteredBeanConfig.class
})
public class OptimizationBeanConfig {

    @Bean
    StrategyPlanner strategyPlanner(RrspRules rrspRules) {
        return new DefaultStrategyPlanner(rrspRules);
    }

    @Bean
    RunningSearches runningSearches() {
        return new DefaultRunningSearches();
    }

    @Bean
    OptimizationEngine optimizationEngine(
            ProjectionEngine projectionEngine,
            ProjectionComparator projectionComparator,
            StressEngine stressEngine,
            PersonalTaxCalculator personalTax,
            PersonalTaxRules personalTaxRules,
            RrspRules rrspRules,
            RespRules respRules,
            WithdrawalLimitsCalculator withdrawalLimits,
            PensionRules pensionRules,
            StrategyPlanner strategyPlanner,
            RunningSearches runningSearches,
            @Value("${financial.engine-version}") String engineVersion,
            AsyncTaskExecutor parallelRuns) {
        return new DefaultOptimizationEngine(
                projectionEngine,
                projectionComparator,
                stressEngine,
                personalTax,
                personalTaxRules,
                rrspRules,
                respRules,
                withdrawalLimits,
                pensionRules,
                strategyPlanner,
                runningSearches,
                engineVersion,
                parallelRuns);
    }

    @Bean
    OptimizationController optimizationController(
            OptimizationEngine optimizationEngine, RunningSearches runningSearches) {
        return new OptimizationController(optimizationEngine, runningSearches);
    }
}
