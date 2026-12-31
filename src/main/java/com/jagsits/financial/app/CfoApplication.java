package com.jagsits.financial.app;

import com.jagsits.financial.accounting.compliance.ComplianceBeanConfig;
import com.jagsits.financial.accounting.gifi.GifiBeanConfig;
import com.jagsits.financial.accounting.reconcile.ReconcileBeanConfig;
import com.jagsits.financial.app.guide.GuideBeanConfig;
import com.jagsits.financial.app.mcp.McpBeanConfig;
import com.jagsits.financial.app.openapi.OpenApiBeanConfig;
import com.jagsits.financial.planning.corporation.projector.CorporateProjectorBeanConfig;
import com.jagsits.financial.planning.investment.InvestmentBeanConfig;
import com.jagsits.financial.planning.optimization.OptimizationBeanConfig;
import com.jagsits.financial.planning.simulation.SimulationBeanConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;

@SpringBootConfiguration
@EnableAutoConfiguration
@Import({
    WebBeanConfig.class,
    IdleShutdownBeanConfig.class,
    McpBeanConfig.class,
    GuideBeanConfig.class,
    OpenApiBeanConfig.class,
    OptimizationBeanConfig.class,
    SimulationBeanConfig.class,
    CorporateProjectorBeanConfig.class,
    InvestmentBeanConfig.class,
    ReconcileBeanConfig.class,
    ComplianceBeanConfig.class,
    GifiBeanConfig.class,
    ProvincesBeanConfig.class
})
public class CfoApplication {

    static void main(String[] args) {
        SpringApplication.run(CfoApplication.class, args);
    }
}
