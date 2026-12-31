package com.jagsits.financial.planning.account;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class SharedAccountBeanConfig {

    @Bean
    AccountNormalizer accountNormalizer() {
        return new DefaultAccountNormalizer();
    }
}
