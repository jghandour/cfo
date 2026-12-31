package com.jagsits.financial.planning.corporation.model;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class CorporateModelBeanConfig {

    @Bean
    CorporationNormalizer corporationNormalizer() {
        return new DefaultCorporationNormalizer();
    }
}
