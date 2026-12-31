package com.jagsits.financial.planning.household.projector;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OntarioHouseholdBeanConfig {

    @Bean
    ProvincialResidenceMapping ontarioResidenceMapping() {
        return new OntarioResidenceMapping();
    }
}
