package com.jagsits.financial.accounting.compliance;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OntarioComplianceBeanConfig {

    @Bean
    ProvincialCompliance ontarioCompliance() {
        return new OntarioCompliance();
    }
}
