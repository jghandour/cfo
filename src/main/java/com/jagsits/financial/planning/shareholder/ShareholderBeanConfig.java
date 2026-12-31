package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.corporate.association.AssociationBeanConfig;
import com.jagsits.financial.personal.attribution.CorporateAttributionBeanConfig;
import com.jagsits.financial.personal.shareholder.ShareholderDebtBeanConfig;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.personal.tosi.TosiBeanConfig;
import com.jagsits.financial.personal.tosi.TosiCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    ReferenceBeanConfig.class,
    TaxBeanConfig.class,
    ShareholderDebtBeanConfig.class,
    CorporateAttributionBeanConfig.class,
    TosiBeanConfig.class,
    AssociationBeanConfig.class
})
public class ShareholderBeanConfig {

    @Bean
    Tosi tosi(TosiCalculator tosiCalculator) {
        return new DefaultTosi(tosiCalculator);
    }
}
