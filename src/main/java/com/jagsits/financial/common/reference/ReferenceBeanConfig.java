package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.CommonBeanConfig;
import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.ResourcePatternUtils;

@Configuration(proxyBeanMethods = false)
@Import(CommonBeanConfig.class)
public class ReferenceBeanConfig {

    @Bean
    ReferenceData referenceData(ResourceLoader resourceLoader) {
        return new DefaultReferenceData(ResourcePatternUtils.getResourcePatternResolver(resourceLoader));
    }

    @Bean
    PublishedYears publishedYears(ReferenceData referenceData, Clock clock) {
        return new DefaultPublishedYears(referenceData, clock);
    }

    @Bean
    Calculators calculators(List<Calculator> calculators) {
        return new DefaultCalculators(calculators);
    }

    @Bean
    ReferenceController referenceController(ReferenceData referenceData) {
        return new ReferenceController(referenceData);
    }
}
