package com.jagsits.financial.accounting.reconcile;

import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.corporate.tax.CorporateTaxBeanConfig;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import jakarta.validation.Validator;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(CorporateTaxBeanConfig.class)
public class ReconcileBeanConfig {

    @Bean
    ReconcileCalculator reconcileCalculator(CorporateTaxCalculator corporateTaxCalculator) {
        return new DefaultReconcileCalculator(corporateTaxCalculator);
    }

    @Bean
    ReconcileNormalizer reconcileNormalizer(Validator validator, Clock clock) {
        return new DefaultReconcileNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<ReconcileRequest, ReconcileResponse> reconcileTool(
            ReconcileCalculator reconcileCalculator, ReconcileNormalizer reconcileNormalizer) {
        return CalculatorTool.<ReconcileRequest, ReconcileResponse>builder()
                .name("accounting-reconcile")
                .requestType(ReconcileRequest.class)
                .responseType(ReconcileResponse.class)
                .run(request -> reconcileCalculator.reconcile(reconcileNormalizer.normalize(request)))
                .calculator(reconcileCalculator)
                .build();
    }

    @Bean
    ReconcileController reconcileController(
            ReconcileCalculator reconcileCalculator,
            ReconcileNormalizer reconcileNormalizer,
            PublishedYears publishedYears) {
        return new ReconcileController(reconcileCalculator, reconcileNormalizer, publishedYears);
    }
}
