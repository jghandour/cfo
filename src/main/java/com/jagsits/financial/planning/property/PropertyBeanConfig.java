package com.jagsits.financial.planning.property;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PropertyBeanConfig {

    @Bean
    PropertyProjector propertyProjector() {
        return new DefaultPropertyProjector();
    }

    @Bean
    PropertyNormalizer propertyNormalizer() {
        return new DefaultPropertyNormalizer();
    }
}
