package com.jagsits.financial.app.mcp;

import com.jagsits.financial.app.AmountPaths;
import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.app.guide.GuideBeanConfig;
import com.jagsits.financial.app.openapi.OpenApiSpec;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.personal.registered.LockedInRules;
import com.jagsits.financial.personal.registered.RegisteredBeanConfig;
import com.jagsits.financial.planning.optimization.OptimizationBeanConfig;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.RunningSearches;
import com.jagsits.financial.planning.projection.PlanProvinces;
import com.jagsits.financial.planning.projection.ProjectionBeanConfig;
import com.jagsits.financial.planning.projection.ProjectionComparator;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.simulation.SimulationBeanConfig;
import com.jagsits.financial.planning.simulation.StressEngine;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceTemplateSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import jakarta.validation.Validator;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "spring.ai.mcp.server.enabled", havingValue = "true", matchIfMissing = true)
@Import({
    ReferenceBeanConfig.class,
    CommonBeanConfig.class,
    RegisteredBeanConfig.class,
    ProjectionBeanConfig.class,
    SimulationBeanConfig.class,
    OptimizationBeanConfig.class,
    GuideBeanConfig.class
})
public class McpBeanConfig {

    @Bean
    ToolSchemas toolSchemas(OpenApiSpec spec) {
        return new DefaultToolSchemas(spec);
    }

    @Bean
    CalculatorTools calculatorTools(
            ToolSchemas toolSchemas, PublishedYears publishedYears, AmountPaths amountPaths, Guide guide) {
        return new DefaultCalculatorTools(toolSchemas, publishedYears, amountPaths, guide);
    }

    @Bean
    PlanTools planTools(
            ToolSchemas toolSchemas,
            AmountPaths amountPaths,
            ProjectionEngine projectionEngine,
            ProjectionComparator projectionComparator,
            StressEngine stressEngine,
            OptimizationEngine optimizationEngine,
            RunningSearches runningSearches,
            Validator validator,
            Guide guide) {
        return new DefaultPlanTools(
                toolSchemas,
                amountPaths,
                projectionEngine,
                projectionComparator,
                stressEngine,
                optimizationEngine,
                runningSearches,
                validator,
                guide);
    }

    @Bean
    GuideResources guideResources(Guide guide) {
        return new DefaultGuideResources(guide);
    }

    @Bean
    ReferenceResources referenceResources(
            PlanProvinces planProvinces, StressEngine stressEngine, LockedInRules lockedInRules) {
        return new DefaultReferenceResources(planProvinces, stressEngine, lockedInRules);
    }

    @Bean
    List<SyncToolSpecification> toolSpecifications(
            CalculatorTools calculatorTools, PlanTools planTools, List<CalculatorTool<?, ?>> tools) {
        return Stream.concat(calculatorTools.specifications(tools).stream(), planTools.specifications().stream())
                .toList();
    }

    /**
     * A request is checked by its own validation, so a tool's errors are its endpoint's, not the SDK's against the
     * schema.
     */
    @Bean
    McpServerCustomizer<McpServer.StatelessSyncSpecification> validatedByTheCalculators() {
        return server -> server.validateToolInputs(false);
    }

    @Bean
    List<SyncResourceTemplateSpecification> resourceTemplateSpecifications(GuideResources guideResources) {
        return guideResources.templates();
    }

    @Bean
    List<SyncResourceSpecification> resourceSpecifications(
            GuideResources guideResources,
            ReferenceResources referenceResources,
            CalculatorTools calculatorTools,
            PlanTools planTools,
            List<CalculatorTool<?, ?>> tools) {
        return Stream.of(
                        guideResources.specifications(),
                        referenceResources.specifications(),
                        calculatorTools.results(tools),
                        planTools.results())
                .flatMap(List::stream)
                .toList();
    }
}
