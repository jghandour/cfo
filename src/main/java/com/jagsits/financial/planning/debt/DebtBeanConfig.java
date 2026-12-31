package com.jagsits.financial.planning.debt;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class DebtBeanConfig {

    @Bean
    DebtProjector debtProjector() {
        return new DefaultDebtProjector();
    }
}
