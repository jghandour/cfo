package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CONSUMER_PRICE_INDEX;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.GIS_SUPPLEMENT;

import com.jagsits.financial.common.reference.IndexedByQuarter;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(OasBeanConfig.class)
public class OntarioGainsBeanConfig {

    @Bean
    ProvincialGisSupplement ontarioGains(ReferenceData reference, IndexedByQuarter<OasTables> oasTables) {
        return new OntarioGains(
                reference.byYear(
                        ReferenceTable.of(GIS_SUPPLEMENT, ON),
                        "benefits/gis-supplement/{year}/on.json",
                        OntarioGainsTables.class),
                reference.read(
                        ReferenceTable.of(CONSUMER_PRICE_INDEX, ON),
                        "benefits/gis-supplement/on-consumer-price-index.json",
                        OntarioConsumerPriceIndex.class),
                oasTables.published());
    }
}
