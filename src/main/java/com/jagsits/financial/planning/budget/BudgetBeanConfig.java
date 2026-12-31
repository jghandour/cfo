package com.jagsits.financial.planning.budget;

import com.jagsits.financial.planning.common.AmountTables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class BudgetBeanConfig {

    @Bean
    BudgetProjector budgetProjector(AmountTables amountTables) {
        return new DefaultBudgetProjector(amountTables);
    }

    @Bean
    BudgetSummarizer budgetSummarizer() {
        return new DefaultBudgetSummarizer();
    }

    @Bean
    BudgetNormalizer budgetNormalizer() {
        return new DefaultBudgetNormalizer();
    }

    @Bean
    BudgetController budgetController(BudgetSummarizer budgetSummarizer) {
        return new BudgetController(budgetSummarizer);
    }
}
