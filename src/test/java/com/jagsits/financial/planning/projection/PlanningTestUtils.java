package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.common.OntarioHolidaysBeanConfig;
import com.jagsits.financial.common.OntarioInsuranceBeanConfig;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.testing.FormPrecision;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.JsonPropertyNames;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.OntarioCorporateTaxBeanConfig;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.OntarioEstateBeanConfig;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.hst.OntarioHstBeanConfig;
import com.jagsits.financial.payroll.OntarioPayrollBeanConfig;
import com.jagsits.financial.personal.attribution.CorporateAttributionRules;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.benefit.child.OntarioChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.credit.OntarioSalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OntarioGainsBeanConfig;
import com.jagsits.financial.personal.registered.OntarioRegisteredBeanConfig;
import com.jagsits.financial.personal.shareholder.ShareholderDebtCalculator;
import com.jagsits.financial.personal.tax.OntarioTaxBeanConfig;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.corporation.model.CorporationNormalizer;
import com.jagsits.financial.planning.corporation.projector.CorporateProjector;
import com.jagsits.financial.planning.household.projector.AccountProjector;
import com.jagsits.financial.planning.household.projector.OntarioHouseholdBeanConfig;
import com.jagsits.financial.planning.optimization.OptimizationBeanConfig;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.StrategyPlanner;
import com.jagsits.financial.planning.simulation.SimulationBeanConfig;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.realty.OntarioRealtyBeanConfig;
import jakarta.validation.Validator;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import org.hibernate.validator.HibernateValidatorConfiguration;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.function.SingletonSupplier;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * Wires the planning engines and their calculators in a single lightweight {@link AnnotationConfigApplicationContext}
 * (no Spring Boot autoconfiguration, web server, OpenAPI or MCP) on the tests' fixed clock (October 30, 2026 in
 * Toronto, docs/testing.md), with every calculator and {@link PlanNormalizer} wrapped to validate requests and form-line
 * precision as the full test context does.
 */
public final class PlanningTestUtils {

    private static final SingletonSupplier<AnnotationConfigApplicationContext> CONTEXT =
            SingletonSupplier.of(PlanningTestUtils::startContext);

    private PlanningTestUtils() {}

    public static ProjectionEngine projectionEngine() {
        return bean(ProjectionEngine.class);
    }

    public static PlanNormalizer planNormalizer() {
        return bean(PlanNormalizer.class);
    }

    public static OptimizationEngine optimizationEngine() {
        return bean(OptimizationEngine.class);
    }

    public static StressEngine stressEngine() {
        return bean(StressEngine.class);
    }

    public static CorporateProjector corporateProjector() {
        return bean(CorporateProjector.class);
    }

    public static AccountProjector accountProjector() {
        return bean(AccountProjector.class);
    }

    public static AccountNormalizer accountNormalizer() {
        return bean(AccountNormalizer.class);
    }

    public static CorporationNormalizer corporationNormalizer() {
        return bean(CorporationNormalizer.class);
    }

    public static StrategyPlanner strategyPlanner() {
        return bean(StrategyPlanner.class);
    }

    public static FromPlan fromPlan() {
        return bean(FromPlan.class);
    }

    public static CapitalPropertyCalculator capitalPropertyCalculator() {
        return bean(CapitalPropertyCalculator.class);
    }

    public static CorporateTaxCalculator corporateTaxCalculator() {
        return bean(CorporateTaxCalculator.class);
    }

    public static EstateIncomeTaxCalculator estateIncomeTaxCalculator() {
        return bean(EstateIncomeTaxCalculator.class);
    }

    public static PersonalTaxCalculator personalTaxCalculator() {
        return bean(PersonalTaxCalculator.class);
    }

    public static PersonalTaxEngine personalTaxEngine() {
        return bean(PersonalTaxEngine.class);
    }

    public static PersonalTaxRules personalTaxRules() {
        return bean(PersonalTaxRules.class);
    }

    public static CorporateAttributionRules corporateAttributionRules() {
        return bean(CorporateAttributionRules.class);
    }

    public static SpousalAttributionCalculator spousalAttributionCalculator() {
        return bean(SpousalAttributionCalculator.class);
    }

    public static AssociationCalculator associationCalculator() {
        return bean(AssociationCalculator.class);
    }

    public static ShareholderDebtCalculator shareholderDebtCalculator() {
        return bean(ShareholderDebtCalculator.class);
    }

    public static PropertyAtDeathCalculator propertyAtDeathCalculator() {
        return bean(PropertyAtDeathCalculator.class);
    }

    public static <T> T bean(Class<T> type) {
        return CONTEXT.obtain().getBean(type);
    }

    private static AnnotationConfigApplicationContext startContext() {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "test",
                        Map.of(
                                "financial.engine-version", "test",
                                "financial.time-zone", "America/Toronto")));
        context.register(
                ProjectionBeanConfig.class,
                OptimizationBeanConfig.class,
                SimulationBeanConfig.class,
                OntarioTaxBeanConfig.class,
                OntarioGainsBeanConfig.class,
                OntarioChildBenefitBeanConfig.class,
                OntarioSalesTaxCreditBeanConfig.class,
                OntarioPayrollBeanConfig.class,
                OntarioCorporateTaxBeanConfig.class,
                OntarioHstBeanConfig.class,
                OntarioHolidaysBeanConfig.class,
                OntarioEstateBeanConfig.class,
                OntarioRegisteredBeanConfig.class,
                OntarioHouseholdBeanConfig.class,
                OntarioInsuranceBeanConfig.class,
                OntarioRealtyBeanConfig.class,
                TestBeanConfig.class);
        context.refresh();
        return context;
    }

    @Configuration(proxyBeanMethods = false)
    static class TestBeanConfig {

        private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
        private static final Set<String> ENTRY_POINTS = Set.of(
                "calculate",
                "optimized",
                "optimizedAndGiven",
                "optimizedAndGivenForTrial",
                "compute",
                "compare",
                "plan");

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(
                    LocalDate.parse("2026-10-30").atStartOfDay(TORONTO).toInstant(), TORONTO);
        }

        @Bean
        LocalValidatorFactoryBean validator() {
            var factory = new LocalValidatorFactoryBean();
            factory.setConfigurationInitializer(configuration -> {
                if (configuration instanceof HibernateValidatorConfiguration hibernate) {
                    hibernate.propertyNodeNameProvider(new JsonPropertyNames());
                }
            });
            return factory;
        }

        @Bean
        static BeanPostProcessor validatingCalculators() {
            return new Validating();
        }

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
                                    && ENTRY_POINTS.contains(method.getName())
                                    && method.getParameterTypes()[0]
                                            .getSimpleName()
                                            .endsWith("Request")) {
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
                                if (result != null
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

            private static void offPrecision(Object calculator, String side, Object value) {
                var off = FormPrecision.offPrecision(value);
                if (!off.isEmpty()) {
                    throw new AssertionError(calculator.getClass().getSimpleName() + "'s " + side
                            + " has amounts off their lines' precision: " + off);
                }
            }

            private static Object validatingPlans(PlanNormalizer normalizer) {
                return Proxy.newProxyInstance(
                        normalizer.getClass().getClassLoader(),
                        normalizer.getClass().getInterfaces(),
                        (_, method, args) -> {
                            if (method.getName().equals("normalize")) {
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
}
