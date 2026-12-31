package com.jagsits.financial.planning.person;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PersonBeanConfig {

    @Bean
    TaxpayerNormalizer taxpayerNormalizer() {
        return new DefaultTaxpayerNormalizer();
    }

    @Bean
    RelationshipNormalizer relationshipNormalizer() {
        return new DefaultRelationshipNormalizer();
    }
}
