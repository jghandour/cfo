package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.planning.common.AmountTables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class DrawdownBeanConfig {

    @Bean
    DrawdownPlanner drawdownPlanner(AmountTables amountTables) {
        return new DefaultDrawdownPlanner(amountTables);
    }

    @Bean
    DrawdownNormalizer drawdownNormalizer() {
        return new DefaultDrawdownNormalizer();
    }
}
