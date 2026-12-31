package com.jagsits.financial.planning.investment;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class InvestmentBeanConfig {

    @Bean
    PortfolioSummarizer portfolioSummarizer() {
        return new DefaultPortfolioSummarizer();
    }

    @Bean
    InvestmentController investmentController(PortfolioSummarizer portfolioSummarizer) {
        return new InvestmentController(portfolioSummarizer);
    }
}
