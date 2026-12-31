package com.jagsits.financial.app;

import com.jagsits.financial.common.specification.SpecificationContextEngine;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.jspecify.annotations.NullMarked;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.support.GenericApplicationContext;

/**
 * The tests' clock, so that what a request leaves to "now" (a calculator's year, GIS's month, a plan's start date)
 * doesn't move with the calendar: October 30, 2026 in Toronto. It stands in for {@code CommonBeanConfig}'s system clock
 * as the primary one, and adds {@link ValidatingCalculatorsBeanConfig} unless the context is a specification's.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FixedClockBeanConfig {

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");

    @Bean
    @Primary
    Clock fixedClock() {
        return Clock.fixed(LocalDate.parse("2026-10-30").atStartOfDay(TORONTO).toInstant(), TORONTO);
    }

    /**
     * Adds the configuration to every context the tests start, {@code @SpringBootTest}'s and the specifications' own
     * {@code SpringApplicationBuilder}'s alike: Spring Boot runs the initializers {@code META-INF/spring.factories}
     * lists (the test classpath's) for every application.
     */
    @NullMarked
    public static class Registration implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        @Override
        public void initialize(ConfigurableApplicationContext context) {
            // Spring Boot's contexts, servlet and plain, are all generic ones.
            if (!(context instanceof GenericApplicationContext generic)) {
                throw new IllegalStateException(
                        "No fixed clock for a " + context.getClass().getName());
            }
            generic.registerBean(FixedClockBeanConfig.class);
            if (!context.getEnvironment().getProperty(SpecificationContextEngine.SPECIFICATION, Boolean.class, false)) {
                generic.registerBean(ValidatingCalculatorsBeanConfig.class);
            }
        }
    }
}
