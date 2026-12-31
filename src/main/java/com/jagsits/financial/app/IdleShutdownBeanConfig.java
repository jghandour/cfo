package com.jagsits.financial.app;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The app stopped after financial.idle-shutdown with no request (IdleShutdown): set by the command line for the app it
 * starts (docs/architecture.md, app: the command line), unset otherwise, so the owner's and the tests' never stop.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("financial.idle-shutdown")
public class IdleShutdownBeanConfig {

    @Bean
    FilterRegistrationBean<IdleShutdown> idleShutdown(
            @Value("${financial.idle-shutdown}") Duration idle, ConfigurableApplicationContext context) {
        return new FilterRegistrationBean<>(
                new IdleShutdown(idle, System::nanoTime, () -> System.exit(SpringApplication.exit(context))));
    }
}
