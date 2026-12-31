package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PROBATE;

import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(EstateBeanConfig.class)
public class OntarioEstateBeanConfig {

    @Bean
    ProvincialProbate ontarioEstateAdministrationTax(ReferenceData reference, TimeLimits timeLimits) {
        var tables = reference.read(ReferenceTable.of(PROBATE, ON), "tax/estate/on.json", OntarioEstateTables.class);
        return new OntarioEstateAdministrationTax(tables.file(), tables.used(), timeLimits);
    }

    @Bean
    ProvincialSuccession ontarioSuccessionLawReformAct(ReferenceData reference) {
        var tables = reference.read(ReferenceTable.of(PROBATE, ON), "tax/estate/on.json", OntarioEstateTables.class);
        return new OntarioSuccessionLawReformAct(tables.file().getSeparationRevokesGiftsFrom());
    }

    @Bean
    ProvincialTrustees ontarioTrusteeAct() {
        return new OntarioTrusteeAct();
    }
}
