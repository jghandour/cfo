package com.jagsits.financial.hst;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.HST;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(HstBeanConfig.class)
public class OntarioHstBeanConfig {

    @Bean
    ProvincialHst ontarioHst(ReferenceData reference) {
        return new OntarioHst(reference.read(ReferenceTable.of(HST, ON), "tax/hst/on.json", HstTables.class));
    }
}
