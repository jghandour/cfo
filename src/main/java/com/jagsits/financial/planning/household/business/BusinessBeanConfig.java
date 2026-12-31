package com.jagsits.financial.planning.household.business;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class BusinessBeanConfig {

    @Bean
    BusinessNormalizer businessNormalizer() {
        return new DefaultBusinessNormalizer();
    }
}
