package com.jagsits.financial.common;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.HOLIDAYS;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.LOSS_RULES;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PRESCRIBED_RATES;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.JsonPropertyNames;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import org.hibernate.validator.HibernateValidatorConfiguration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

@Configuration(proxyBeanMethods = false)
public class CommonBeanConfig {

    /** Federal law's holidays (Interpretation Act s. 35(1)), and each province's, for every calculator's time limits. */
    @Bean
    TimeLimits timeLimits(ReferenceData reference, List<TimeLimits.ProvincialHolidays> provinces) {
        return new DefaultTimeLimits(
                reference.read(ReferenceTable.of(HOLIDAYS, FEDERAL), "holidays/federal.json", Holidays.class),
                provinces);
    }

    @Bean
    LossRules lossRules(ReferenceData reference) {
        return reference
                .read(ReferenceTable.of(LOSS_RULES, FEDERAL), LossRules.FILE, LossRules.class)
                .file();
    }

    @Bean
    Undated<PrescribedRates> prescribedRates(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(PRESCRIBED_RATES, FEDERAL), "tax/prescribed-rates.json", PrescribedRates.class);
    }

    /** The calendar day the household lives by: {@code financial.time-zone}. */
    @Bean
    Clock clock(@Value("${financial.time-zone}") ZoneId zone) {
        return Clock.system(zone);
    }

    /**
     * Projections run together (a search's candidates and its spending guesses, stress runs): a virtual thread each, so
     * a run waiting on the runs it started frees its core for them, where a fixed pool's threads could all be waiting.
     */
    @Bean
    AsyncTaskExecutor parallelRuns() {
        var executor = new SimpleAsyncTaskExecutor("run-");
        executor.setVirtualThreads(true);
        return executor;
    }

    @Bean
    ValidationConfigurationCustomizer jsonPropertyNames() {
        return configuration -> {
            if (configuration instanceof HibernateValidatorConfiguration hibernate) {
                hibernate.propertyNodeNameProvider(new JsonPropertyNames());
            }
        };
    }
}
