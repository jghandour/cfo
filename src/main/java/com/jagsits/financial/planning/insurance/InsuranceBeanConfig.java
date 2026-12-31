package com.jagsits.financial.planning.insurance;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.ProvincialInsuranceLaw;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class InsuranceBeanConfig {

    @Bean
    LifeInsuranceProjector lifeInsuranceProjector(List<ProvincialInsuranceLaw> provinces) {
        return new DefaultLifeInsuranceProjector(ByProvince.of(provinces, ProvincialInsuranceLaw::province));
    }

    @Bean
    LifeInsuranceNormalizer lifeInsuranceNormalizer() {
        return new DefaultLifeInsuranceNormalizer();
    }
}
