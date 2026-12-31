package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.testing.FormPrecision;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Validator;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Set;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * The calculators validate nothing (their endpoints and tools do, once): this wraps each calculator bean in the tests'
 * contexts so that a request the projection builds for one that breaks a constraint fails the scenario or invariant
 * that built it. Not in the application's configuration.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ValidatingCalculatorsBeanConfig {

    /**
     * Off while a benchmark counts or times its runs: validating is the guard's work, not the projection's, so its runs
     * before are validated and the measured ones not.
     */
    private static volatile boolean suspended;

    private static final Set<String> ENTRY_POINTS = Set.of(
            "calculate", "optimized", "optimizedAndGiven", "optimizedAndGivenForTrial", "compute", "compare", "plan");

    public static void unvalidated(Runnable run) {
        suspended = true;
        try {
            run.run();
        } finally {
            suspended = false;
        }
    }

    @Bean
    static BeanPostProcessor validatingCalculators() {
        return new Validating();
    }

    @NullMarked
    private static final class Validating implements BeanPostProcessor, BeanFactoryAware {

        private @Nullable BeanFactory beans;
        private volatile @Nullable Validator validator;
        private final Cache<Object, Boolean> validRequestsCache =
                Caffeine.newBuilder().maximumSize(1024).build();
        private final Cache<Object, Boolean> validResponsesCache =
                Caffeine.newBuilder().weakKeys().maximumSize(4096).build();

        @Override
        public void setBeanFactory(BeanFactory beanFactory) {
            this.beans = beanFactory;
        }

        private Validator validator() {
            var v = validator;
            if (v == null) {
                v = requireNonNull(beans).getBean(Validator.class);
                validator = v;
            }
            return v;
        }

        @Override
        public Object postProcessAfterInitialization(Object bean, String name) {
            if (bean instanceof PlanNormalizer normalizer) {
                return validatingPlans(normalizer);
            }
            if (!(bean instanceof Calculator)) {
                return bean;
            }
            return Proxy.newProxyInstance(
                    bean.getClass().getClassLoader(), bean.getClass().getInterfaces(), (_, method, args) -> {
                        if (args != null
                                && !suspended
                                && ENTRY_POINTS.contains(method.getName())
                                && method.getParameterTypes()[0].getSimpleName().endsWith("Request")) {
                            var req = args[0];
                            if (req != null && validRequestsCache.getIfPresent(req) == null) {
                                var violations = validator().validate(req).stream()
                                        .map(ValidationError::of)
                                        .toList();
                                if (!violations.isEmpty()) {
                                    throw new InvalidRequestException(violations);
                                }
                                offPrecision(bean, "request", req);
                                validRequestsCache.put(req, Boolean.TRUE);
                            }
                        }
                        try {
                            var result = method.invoke(bean, args);
                            if (!suspended
                                    && result != null
                                    && ENTRY_POINTS.contains(method.getName())
                                    && validResponsesCache.getIfPresent(result) == null) {
                                offPrecision(bean, "response", result);
                                validResponsesCache.put(result, Boolean.TRUE);
                            }
                            return result;
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }

        /**
         * A request's or response's amounts on form lines are at their lines' precision (the API rounds inputs as it
         * reads them; what the projection builds in memory and what a calculator returns must already be): one off
         * fails the test.
         */
        private static void offPrecision(Object calculator, String side, Object value) {
            var off = FormPrecision.offPrecision(value);
            if (!off.isEmpty()) {
                throw new AssertionError(calculator.getClass().getSimpleName() + "'s " + side
                        + " has amounts off their lines' precision: " + off);
            }
        }

        /**
         * The app validates a plan once, at its entry point; in the tests every plan normalized is, the variants the
         * engine makes of it too (a search's candidates, a stress case's lives), so one made invalid fails the test.
         */
        private static Object validatingPlans(PlanNormalizer normalizer) {
            return Proxy.newProxyInstance(
                    normalizer.getClass().getClassLoader(),
                    normalizer.getClass().getInterfaces(),
                    (_, method, args) -> {
                        if (!suspended && method.getName().equals("normalize")) {
                            normalizer.validate((ProjectionRequest) args[0]);
                        }
                        try {
                            return method.invoke(normalizer, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }
}
