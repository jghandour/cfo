package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OntarioHolidaysBeanConfig;
import com.jagsits.financial.common.OntarioInsuranceBeanConfig;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.corporate.tax.OntarioCorporateTaxBeanConfig;
import com.jagsits.financial.estate.OntarioEstateBeanConfig;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.hst.OntarioHstBeanConfig;
import com.jagsits.financial.payroll.OntarioPayrollBeanConfig;
import com.jagsits.financial.personal.benefit.child.OntarioChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.credit.OntarioSalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OntarioGainsBeanConfig;
import com.jagsits.financial.personal.registered.OntarioRegisteredBeanConfig;
import com.jagsits.financial.personal.tax.OntarioTaxBeanConfig;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.planning.household.projector.OntarioHouseholdBeanConfig;
import com.jagsits.financial.realty.OntarioRealtyBeanConfig;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;

/**
 * Every solver's warning a calculator the projection uses gives reaches the projection's warnings, {@code project}'s and
 * {@code outcome}'s: the calculators' answers here carry one of each solver's, about a person of their own, as no plan
 * makes each search stop short (SolverTest). The personal tax calculator's are those of the filings the carry-backs
 * read (a loss carried back, no shares at a death: accounts/superficial-loss-carried-back), the shares at death
 * calculator's those of the shares at the last death (estates/shares-at-death-fifty-percent-refund).
 */
class SolverWarningsReachTheProjectionTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/projections");
    private static final PersonId FROM_PERSONAL_TAX = PersonId.of("from-personal-tax");
    private static final PersonId FROM_SHARES_AT_DEATH = PersonId.of("from-shares-at-death");
    private static final AnnotationConfigApplicationContext CONTEXT = startContext();

    @AfterAll
    static void close() {
        CONTEXT.close();
    }

    private final ProjectionEngine engine = CONTEXT.getBean(ProjectionEngine.class);

    @Test
    void thePersonalTaxCalculatorsReachTheProjection() throws Exception {
        assertReach(request("accounts/superficial-loss-carried-back"), FROM_PERSONAL_TAX);
    }

    @Test
    void theSharesAtDeathCalculatorsReachTheProjection() throws Exception {
        assertReach(request("estates/shares-at-death-fifty-percent-refund"), FROM_SHARES_AT_DEATH);
    }

    private void assertReach(ProjectionRequest request, PersonId from) {
        var every = Arrays.stream(Solver.values()).map(s -> s + "_NOT_SETTLED").collect(Collectors.toSet());

        var projected = engine.project(request, false).warnings().stream()
                .map(w -> w.nominal())
                .toList();
        var unsettled = engine.outcome(request, RunInputs.PLAN).unsettled();

        assertThat(codesAbout(projected, from)).isEqualTo(every);
        assertThat(codesAbout(unsettled, from)).isEqualTo(every);
    }

    private static Set<String> codesAbout(List<Warning> warnings, PersonId from) {
        return warnings.stream()
                .filter(w -> w.about().contains(from))
                .map(Warning::code)
                .collect(Collectors.toSet());
    }

    private static ProjectionRequest request(String scenario) throws Exception {
        return Json.mapper()
                .readValue(
                        Files.readString(SCENARIOS.resolve(scenario).resolve("request.json")), ProjectionRequest.class);
    }

    /** The answer's warnings and each solver's, in the year, about {@code from}. */
    private static List<Warning> plus(List<Warning> warnings, Year year, PersonId from) {
        var all = new ArrayList<>(warnings);
        for (var solver : Solver.values()) {
            all.add(solver.notSettled(
                    year,
                    List.of(from),
                    Convergence.builder()
                            .measure(solver.measure())
                            .steps(1)
                            .limit(1)
                            .missed(Money.CENT)
                            .build()));
        }
        return all;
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
                PlanningTestUtils.TestBeanConfig.class,
                EveryWarning.class);
        context.refresh();
        return context;
    }

    @Configuration(proxyBeanMethods = false)
    static class EveryWarning {

        @Bean
        static BeanPostProcessor everySolversWarning() {
            return new Adding();
        }
    }

    /** Adds each solver's warning to the personal tax calculator's and the shares at death calculator's answers. */
    @NullMarked
    private static final class Adding implements BeanPostProcessor {

        @Override
        public Object postProcessAfterInitialization(Object bean, String name) {
            if (!(bean instanceof PersonalTaxCalculator) && !(bean instanceof SharesAtDeathCalculator)) {
                return bean;
            }
            return Proxy.newProxyInstance(
                    bean.getClass().getClassLoader(), bean.getClass().getInterfaces(), (_, method, args) -> {
                        try {
                            return added(method.invoke(bean, args));
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }

        @SuppressWarnings("unchecked") // the personal tax calculator's optimized answer is its request's and response's
        private static @Nullable Object added(@Nullable Object answer) {
            return switch (answer) {
                case PersonalTaxResponse response ->
                    response.withWarnings(plus(response.warnings(), response.year(), FROM_PERSONAL_TAX));
                case Optimized<?, ?> optimized
                when optimized.result() instanceof PersonalTaxResponse response ->
                    ((Optimized<Object, Object>) optimized)
                            .toBuilder()
                                    .result(response.withWarnings(
                                            plus(response.warnings(), response.year(), FROM_PERSONAL_TAX)))
                                    .build();
                case SharesAtDeath shares ->
                    shares.toBuilder()
                            .warnings(plus(shares.warnings(), shares.year(), FROM_SHARES_AT_DEATH))
                            .build();
                case null, default -> answer;
            };
        }
    }
}
