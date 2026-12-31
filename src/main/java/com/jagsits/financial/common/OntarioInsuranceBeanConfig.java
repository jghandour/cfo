package com.jagsits.financial.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OntarioInsuranceBeanConfig {

    @Bean
    ProvincialInsuranceLaw ontarioInsuranceAct() {
        return new OntarioInsuranceAct();
    }
}
